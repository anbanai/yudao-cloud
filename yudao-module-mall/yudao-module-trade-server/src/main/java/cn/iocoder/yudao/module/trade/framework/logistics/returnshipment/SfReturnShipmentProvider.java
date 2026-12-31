package cn.iocoder.yudao.module.trade.framework.logistics.returnshipment;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class SfReturnShipmentProvider implements ReturnShipmentProvider {

    private static final DateTimeFormatter PICKUP_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Value("${yudao.trade.logistics.sf.return-shipment-enabled:false}")
    private boolean enabled;

    @Value("${yudao.trade.logistics.sf.return-shipment-api-service-code:EXP_RECE_CREATE_ORDER}")
    private String apiServiceCode;

    @Value("${yudao.trade.logistics.sf.return-shipment-express-type-id:}")
    private String returnShipmentExpressTypeId;

    @Value("${yudao.trade.logistics.sf.return-shipment-fee-unit:fen}")
    private String feeUnit;

    @Resource
    private SfOpenApiClient openApiClient;
    @Resource
    private TradeLogisticsAccountMapper accountMapper;
    @Resource
    private ProductMerchantApi productMerchantApi;

    @Override
    public String getCode() {
        return "SF";
    }

    @Override
    public boolean isAvailable() {
        return enabled && StrUtil.isNotBlank(apiServiceCode);
    }

    @Override
    public Result create(AfterSaleReturnShipmentDO shipment) {
        TradeLogisticsAccountDO account = requireAccount(shipment);
        ObjectNode request = buildRequest(account, shipment);
        JsonNode response = openApiClient.invoke(account, apiServiceCode, request);
        String waybill = text(response, "waybillNo", "mailNo", "waybill");
        if (waybill == null) {
            JsonNode list = response.path("waybillNoInfoList");
            if (list.isArray() && !list.isEmpty()) waybill = text(list.get(0), "waybillNo", "mailNo");
        }
        if (waybill == null || waybill.isBlank()) {
            throw new SfApiException("WAYBILL_NOT_FOUND", "顺丰退货接口未返回运单号", true, null);
        }
        Integer estimatedFee = fee(response, "estimatedFee", "estimateFee", "fee");
        registerRouteBestEffort(account, waybill, phoneSuffix(shipment));
        return new Result(shipment.getProviderOrderNo(), waybill, "PICKUP_PENDING",
                response.toString(), estimatedFee, null);
    }

    @Override
    public Result query(AfterSaleReturnShipmentDO shipment) {
        TradeLogisticsAccountDO account = requireAccount(shipment);
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("orderId", shipment.getProviderOrderNo())
                .put("searchType", 1).put("language", "zh-CN");
        JsonNode response = openApiClient.invoke(account, SfLogisticsClient.SEARCH_ORDER, request);
        String waybill = text(response, "waybillNo", "mailNo");
        Integer estimatedFee = fee(response, "estimatedFee", "estimateFee", "fee");
        Integer actualFee = fee(response, "actualFee", "realFee", "fee");
        // Order-result lookup only confirms order/waybill creation; it is not a logistics route.
        return new Result(shipment.getProviderOrderNo(), waybill, null, response.toString(),
                estimatedFee, actualFee);
    }

    @Override
    public void cancel(AfterSaleReturnShipmentDO shipment) {
        TradeLogisticsAccountDO account = requireAccount(shipment);
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("orderId", shipment.getProviderOrderNo())
                .put("dealType", 2).put("language", "zh-CN");
        JsonNode response;
        try {
            response = openApiClient.invoke(account, SfLogisticsClient.UPDATE_ORDER, request);
        } catch (SfApiException ex) {
            // 首次撤单成功但响应超时，重试时顺丰返回“订单已消单”。
            if ("8037".equals(ex.getCode())) {
                return;
            }
            throw ex;
        }
        if (response == null || response.path("resStatus").asInt() != 2
                || !shipment.getProviderOrderNo().equals(response.path("orderId").asText())) {
            throw new SfApiException("CANCEL_UNCONFIRMED", "顺丰未确认原订单撤单成功", true, null);
        }
    }

    @Override
    public TraceResult queryTraces(AfterSaleReturnShipmentDO shipment) {
        if (StrUtil.isBlank(shipment.getWaybillNo())) return new TraceResult(List.of(), "退货运单号为空");
        TradeLogisticsAccountDO account = requireAccount(shipment);
        // 运单号单独查询依赖付款月结卡绑定。自建退货单优先使用原下单账号和 orderId。
        TraceResult orderResult = StrUtil.isBlank(shipment.getProviderOrderNo()) ? null
                : queryRoutes(account, shipment, 2, shipment.getProviderOrderNo(), null);
        if (orderResult != null && !orderResult.traces().isEmpty()) return orderResult;
        TraceResult waybillResult = queryRoutes(account, shipment, 1, shipment.getWaybillNo(), phoneSuffix(shipment));
        if (orderResult == null || !waybillResult.traces().isEmpty()) return waybillResult;
        return new TraceResult(List.of(), orderResult.emptyReason() + "；" + waybillResult.emptyReason());
    }

    private TraceResult queryRoutes(TradeLogisticsAccountDO account, AfterSaleReturnShipmentDO shipment,
                                    int trackingType, String trackingNumber, String checkPhoneNo) {
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("trackingType", trackingType)
                .put("methodType", 1).put("language", "zh-CN");
        request.putArray("trackingNumber").add(trackingNumber);
        if (checkPhoneNo != null) request.put("checkPhoneNo", checkPhoneNo);
        JsonNode response = openApiClient.invoke(account, SfLogisticsClient.SEARCH_ROUTES, request);
        if (response != null && response.isTextual()) {
            response = JsonUtils.parseTree(response.asText());
        }
        List<Trace> result = new ArrayList<>();
        collectRoutes(response, result, shipment.getWaybillNo());
        if (!result.isEmpty()) return new TraceResult(result, null);
        JsonNode reason = response.path("routeResps").path(0).path("reasonCode");
        String code = (reason.isArray() ? reason.path(0) : reason).asText("");
        // 仅输出有限格式的原因码，不透传第三方报文、手机号或 reasonRemark。
        String reasonCode = code.matches("[a-zA-Z0-9_-]{1,32}") ? code : "未提供";
        String mode = trackingType == 2 ? "客户订单号" : (checkPhoneNo == null ? "运单号" : "运单号+电话校验");
        log.info("[queryRoutes][shipmentId={}, mode={}, emptyReasonCode={}]", shipment.getId(), mode, reasonCode);
        return new TraceResult(List.of(), "顺丰按" + mode + "查询无轨迹，原因码：" + reasonCode);
    }

    private static String phoneSuffix(AfterSaleReturnShipmentDO shipment) {
        // 仅使用创建顺丰运单时的寄收件快照，保留尾号的前导零。
        for (String phone : new String[]{shipment.getPickupMobile(), shipment.getWarehousePhone()}) {
            if (StrUtil.isBlank(phone)) continue;
            String digits = phone.replaceAll("[\\s()+-]", "");
            if (digits.matches("[0-9]{7,20}")) return digits.substring(digits.length() - 4);
        }
        return null;
    }

    @Override
    public void registerRoutes(AfterSaleReturnShipmentDO shipment) {
        if (shipment == null || StrUtil.isBlank(shipment.getWaybillNo())) return;
        try {
            registerRouteBestEffort(requireAccount(shipment), shipment.getWaybillNo(), phoneSuffix(shipment));
        } catch (RuntimeException exception) {
            log.warn("[registerRoutes][顺丰退货运单 {} 路由注册失败，将依赖路由查询补偿]",
                    shipment.getWaybillNo(), exception);
        }
    }

    /** Registers the reverse waybill for SF route pushes; route queries remain the fallback. */
    private void registerRouteBestEffort(TradeLogisticsAccountDO account, String waybillNo, String checkPhoneNo) {
        // EXP_RECE_REGISTER_ROUTE has its own schema. type=2 registers by SF waybill
        // number using attributeNo. The trackingNumber array belongs to route queries.
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("type", "2")
                .put("attributeNo", waybillNo).put("language", "zh-CN");
        if (checkPhoneNo != null) request.put("checkPhoneNo", checkPhoneNo);
        try {
            openApiClient.invoke(account, SfLogisticsClient.REGISTER_ROUTE, request);
        } catch (RuntimeException exception) {
            // Do not fail a valid waybill creation merely because route subscription failed.
            // The buyer/admin can still refresh the route through EXP_RECE_SEARCH_ROUTES.
            log.warn("[registerRouteBestEffort][顺丰退货运单 {} 路由注册失败，将依赖路由查询补偿]", waybillNo, exception);
        }
    }

    private TradeLogisticsAccountDO requireAccount(AfterSaleReturnShipmentDO shipment) {
        TradeLogisticsAccountDO account = shipment.getAccountId() == null ? null : accountMapper.selectById(shipment.getAccountId());
        if (account == null || account.getStatus() == null || account.getStatus() != 0) {
            throw new SfApiException("SF_ACCOUNT_NOT_CONFIGURED", "顺丰物流账号未配置或已停用");
        }
        return account;
    }

    private ObjectNode buildRequest(TradeLogisticsAccountDO account, AfterSaleReturnShipmentDO shipment) {
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("language", "zh-CN")
                .put("orderId", shipment.getProviderOrderNo())
                .put("remark", buildRemark(shipment))
                .put("expressTypeId", resolveExpressTypeId(shipment, account)).put("payMethod", 2)
                .put("parcelQty", 1).put("totalWeight", shipment.getPackageWeight().doubleValue());
        if (AfterSaleWayEnum.EXCHANGE.getWay().equals(shipment.getAfterSaleWay())
                && StrUtil.isNotBlank(shipment.getMonthlyCard())) {
            request.put("monthlyCard", shipment.getMonthlyCard());
        }
        ArrayNode contacts = request.putArray("contactInfoList");
        contacts.add(contact(1, shipment.getPickupName(), shipment.getPickupMobile(), shipment.getPickupProvince(),
                shipment.getPickupCity(), shipment.getPickupDistrict(), shipment.getPickupAddress()));
        contacts.add(contact(2, shipment.getWarehouseName(), shipment.getWarehousePhone(), shipment.getWarehouseProvince(),
                shipment.getWarehouseCity(), shipment.getWarehouseDistrict(), shipment.getWarehouseAddress()));
        if (shipment.getAppointmentTime() != null) {
            request.put("sendStartTm", shipment.getAppointmentTime().format(PICKUP_TIME_FORMAT));
            request.put("isDocall", 1);
            request.putArray("extraInfoList").addObject()
                    .put("attrName", "pickupAppointEndTime")
                    .put("attrVal", shipment.getAppointmentTime().plusHours(2).format(PICKUP_TIME_FORMAT));
        }
        request.putArray("cargoDetails").addObject().put("name", "退货商品").put("count", 1).put("unit", "件");
        return request;
    }

    private String buildRemark(AfterSaleReturnShipmentDO shipment) {
        if (shipment.getMerchantId() == null) return "退换货";
        Map<Long, String> names = productMerchantApi == null ? null
                : productMerchantApi.getAvailableNames(List.of(shipment.getMerchantId())).getCheckedData();
        String merchantName = names == null ? null : names.get(shipment.getMerchantId());
        return "【" + StrUtil.blankToDefault(merchantName, "商家 #" + shipment.getMerchantId()) + "】退换货";
    }

    private ObjectNode contact(int type, String name, String phone, String province, String city,
                               String district, String address) {
        return JsonNodeFactory.instance.objectNode().put("contactType", type).put("contact", name)
                .put("tel", phone).put("province", province).put("city", city)
                .put("county", district).put("address", address);
    }

    private int resolveExpressTypeId(AfterSaleReturnShipmentDO shipment, TradeLogisticsAccountDO account) {
        String value = StrUtil.blankToDefault(shipment.getServiceCode(),
                StrUtil.blankToDefault(returnShipmentExpressTypeId, account.getServiceCode()));
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new SfApiException("RETURN_EXPRESS_TYPE_INVALID", "顺丰退货产品类型未正确配置", false, exception);
        }
    }

    /** Maps documented/common SF route opCodes to the internal lifecycle. Unknown codes are not logistics states. */
    private String routeStatus(JsonNode route) {
        String official = SfReturnRouteStatus.resolve(text(route, "firstStatusName"),
                text(route, "opCode", "opcode"));
        if (official != null) return official;
        String value = text(route, "opCode", "opcode", "status", "orderStatus", "remark", "reasonName", "description");
        if (value == null) return null;
        String normalized = value.trim().toUpperCase();
        String description = text(route, "remark", "reasonName", "description");
        if (description != null) {
            if (description.contains("问题件") || description.contains("异常") || description.contains("拒收")) {
                return "EXCEPTION";
            }
            if (description.contains("已签收") || description.contains("已送达")) return "DELIVERED";
            if (description.contains("已揽收") || description.contains("已收取快件") || description.contains("收件成功")) {
                return "PICKED_UP";
            }
        }
        return switch (normalized) {
            case "10", "50", "已收件", "收件", "揽收", "快件揽收", "已揽收" -> "PICKED_UP";
            case "2", "3", "在途中", "运输中", "派送中" -> "IN_TRANSIT";
            case "4", "80", "已签收", "签收" -> "DELIVERED";
            case "5", "问题件", "异常", "拒收" -> "EXCEPTION";
            default -> "UNKNOWN";
        };
    }

    private void collectRoutes(JsonNode node, List<Trace> result, String waybillNo) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            throw new SfApiException("INVALID_ROUTE_RESPONSE", "顺丰路由响应缺少轨迹数据");
        }
        if (node.isArray()) {
            node.forEach(item -> collectRoutes(item, result, waybillNo));
            return;
        }
        String mailNo = text(node, "mailNo", "mailno", "waybillNo");
        if (mailNo != null && !waybillNo.equalsIgnoreCase(mailNo.trim())) {
            throw new SfApiException("ROUTE_WAYBILL_MISMATCH", "顺丰返回运单号与查询运单不一致");
        }
        if (node.has("routeResps")) {
            collectRoutes(node.get("routeResps"), result, waybillNo);
            return;
        }
        if (node.has("routes")) {
            if (node.get("routes").isNull()) return;
            collectRoutes(node.get("routes"), result, waybillNo);
            return;
        }
        // 有原因码的空路由可能省略 routes，不应当作解析失败而阻止补查。
        if (node.hasNonNull("reasonCode") && !node.hasNonNull("acceptTime")
                && !node.hasNonNull("opCode") && !node.hasNonNull("remark")) return;
        String description = text(node, "remark", "reasonName", "description");
        if (description == null) {
            throw new SfApiException("INVALID_ROUTE_RESPONSE", "顺丰路由响应无法识别或缺少轨迹描述");
        }
        String eventId = text(node, "id", "eventId", "event_id");
        if (eventId == null) {
            // EXP_RECE_SEARCH_ROUTES commonly returns no event identifier. Hash the full
            // official route object so repeated queries are idempotent without collapsing
            // separate events that happen to share the same opcode.
            eventId = "SF-" + DigestUtil.sha256Hex(node.toString());
        }
        String routeStatus = routeStatus(node);
        LocalDateTime time = parseTime(text(node, "acceptTime", "operateTime", "time"));
        result.add(new Trace(eventId, routeStatus, description, text(node, "acceptAddress", "location"), time, node.toString()));
    }

    private LocalDateTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try { return LocalDateTime.parse(value.replace(' ', 'T')); }
        catch (RuntimeException ignored) { return null; }
    }

    private String text(JsonNode node, String... names) {
        if (node == null) return null;
        for (String name : names) if (node.hasNonNull(name) && !node.get(name).asText().isBlank()) return node.get(name).asText();
        return null;
    }

    private Integer fee(JsonNode node, String... names) {
        String value = text(node, names);
        if (value == null) return null;
        try {
            double amount = Double.parseDouble(value);
            return "yuan".equalsIgnoreCase(feeUnit) ? (int) Math.round(amount * 100) : (int) Math.round(amount);
        }
        catch (NumberFormatException ignored) { return null; }
    }
}
