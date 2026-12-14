package cn.iocoder.yudao.module.trade.framework.logistics.returnshipment;

import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeMerchantLogisticsConfigMapper;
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
    private TradeMerchantLogisticsConfigMapper merchantLogisticsConfigMapper;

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
        registerRouteBestEffort(account, waybill);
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
        openApiClient.invoke(account, SfLogisticsClient.UPDATE_ORDER, request);
    }

    @Override
    public List<Trace> queryTraces(AfterSaleReturnShipmentDO shipment) {
        if (shipment.getWaybillNo() == null || shipment.getWaybillNo().isBlank()) return List.of();
        TradeLogisticsAccountDO account = requireAccount(shipment);
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("trackingType", 1)
                .put("methodType", 1).put("language", "zh-CN");
        request.putArray("trackingNumber").add(shipment.getWaybillNo());
        JsonNode response = openApiClient.invoke(account, SfLogisticsClient.SEARCH_ROUTES, request);
        List<Trace> result = new ArrayList<>();
        collectRoutes(response, result);
        return result;
    }

    @Override
    public void registerRoutes(AfterSaleReturnShipmentDO shipment) {
        if (shipment == null || StrUtil.isBlank(shipment.getWaybillNo())) return;
        try {
            registerRouteBestEffort(requireAccount(shipment), shipment.getWaybillNo());
        } catch (RuntimeException exception) {
            log.warn("[registerRoutes][顺丰退货运单 {} 路由注册失败，将依赖路由查询补偿]",
                    shipment.getWaybillNo(), exception);
        }
    }

    /** Registers the reverse waybill for SF route pushes; route queries remain the fallback. */
    private void registerRouteBestEffort(TradeLogisticsAccountDO account, String waybillNo) {
        // EXP_RECE_REGISTER_ROUTE has its own schema. type=2 registers by SF waybill
        // number using attributeNo. The trackingNumber array belongs to route queries.
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("type", "2")
                .put("attributeNo", waybillNo).put("language", "zh-CN");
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
        String monthlyCard = resolveMonthlyCard(shipment);
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("language", "zh-CN")
                .put("orderId", shipment.getProviderOrderNo()).put("monthlyCard", monthlyCard)
                .put("remark", "退换货")
                .put("expressTypeId", resolveExpressTypeId(shipment, account)).put("payMethod", 1)
                .put("parcelQty", 1).put("totalWeight", shipment.getPackageWeight().doubleValue());
        ArrayNode contacts = request.putArray("contactInfoList");
        contacts.add(contact(1, shipment.getPickupName(), shipment.getPickupMobile(), shipment.getPickupProvince(),
                shipment.getPickupCity(), shipment.getPickupDistrict(), shipment.getPickupAddress()));
        contacts.add(contact(2, shipment.getWarehouseName(), shipment.getWarehousePhone(), shipment.getWarehouseProvince(),
                shipment.getWarehouseCity(), shipment.getWarehouseDistrict(), shipment.getWarehouseAddress()));
        if (shipment.getAppointmentTime() != null) {
            request.put("sendStartTm", shipment.getAppointmentTime().format(PICKUP_TIME_FORMAT));
            request.put("isDocall", 1);
        }
        request.putArray("cargoDetails").addObject().put("name", "退货商品").put("count", 1).put("unit", "件");
        return request;
    }

    private String resolveMonthlyCard(AfterSaleReturnShipmentDO shipment) {
        if (StrUtil.isNotBlank(shipment.getMonthlyCard())) return shipment.getMonthlyCard();
        // 历史预约单没有结算卡快照，沿用预约所属商家的卡号。
        var config = shipment.getMerchantId() == null ? null
                : merchantLogisticsConfigMapper.selectByMerchantId(shipment.getMerchantId());
        if (config == null || StrUtil.isBlank(config.getMonthlyCard())) {
            throw new SfApiException("MERCHANT_MONTHLY_CARD_NOT_CONFIGURED", "商家未配置顺丰月结卡");
        }
        return config.getMonthlyCard();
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
        String value = text(route, "opCode", "opcode", "status", "orderStatus", "remark", "reasonName", "description");
        if (value == null) return null;
        String normalized = value.trim().toUpperCase();
        String description = text(route, "remark", "reasonName", "description");
        if (description != null) {
            if (description.contains("签收") || description.contains("已送达")) return "DELIVERED";
            if (description.contains("问题件") || description.contains("异常") || description.contains("拒收")) {
                return "EXCEPTION";
            }
            if (description.contains("揽收") || description.contains("已收取快件") || description.contains("收件成功")) {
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

    private void collectRoutes(JsonNode node, List<Trace> result) {
        if (node == null || node.isMissingNode()) return;
        if (node.isArray()) { node.forEach(item -> collectRoutes(item, result)); return; }
        if (node.has("routeResps")) { collectRoutes(node.get("routeResps"), result); return; }
        if (node.has("routes")) { collectRoutes(node.get("routes"), result); return; }
        String eventId = text(node, "id", "eventId", "event_id");
        if (eventId == null) {
            // EXP_RECE_SEARCH_ROUTES commonly returns no event identifier. Hash the full
            // official route object so repeated queries are idempotent without collapsing
            // separate events that happen to share the same opcode.
            eventId = "SF-" + DigestUtil.sha256Hex(node.toString());
        }
        String description = text(node, "remark", "reasonName", "description");
        if (description == null) return;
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
