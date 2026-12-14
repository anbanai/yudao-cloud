package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.hutool.core.util.IdUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleReturnShipmentManualReqVO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleOperateTypeEnum;
import cn.iocoder.yudao.module.trade.service.aftersale.bo.AfterSaleLogCreateReqBO;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.framework.ip.core.Area;
import cn.iocoder.yudao.framework.ip.core.enums.AreaTypeEnum;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleRespVO.ReturnRecipient;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleReturnRecipientReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppReturnShipmentCreateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnTraceMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.service.logistics.TradeMerchantLogisticsConfigService;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.ReturnShipmentFeePayerEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.ReturnShipmentStatusEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.returnshipment.ReturnShipmentProvider;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Value;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

@Service
@Slf4j
public class AfterSaleReturnShipmentServiceImpl implements AfterSaleReturnShipmentService {

    // 超过顺丰请求超时时间后留出落库余量，允许重试因进程中断而未完成的撤单。
    private static final int CANCEL_REQUEST_TIMEOUT_MINUTES = 2;

    @Value("${yudao.trade.logistics.sf.return-shipment-estimated-fee-per-kg:0}")
    private Integer estimatedFeePerKg;

    @Resource private AfterSaleLogService afterSaleLogService;
    @Resource private AfterSaleMapper afterSaleMapper;
    @Resource private AfterSaleReturnShipmentMapper shipmentMapper;
    @Resource private AfterSaleReturnTraceMapper traceMapper;
    @Resource private TradeLogisticsAccountMapper accountMapper;
    @Resource private TradeMerchantLogisticsConfigService merchantLogisticsConfigService;
    @Resource private TradeOrderItemMapper orderItemMapper;
    @Resource private TradeOrderSubMapper orderSubMapper;
    @Resource private DeliveryExpressService deliveryExpressService;
    @Resource private MemberAddressApi memberAddressApi;
    @Resource private TradeOrderQueryService tradeOrderQueryService;
    @Resource private ReturnShipmentProvider returnShipmentProvider;
    @Resource private ReturnShipmentFeePolicy returnShipmentFeePolicy;
    @Resource private PlatformTransactionManager transactionManager;

    @Override
    public ReturnRecipient getPickupRecipient(AfterSaleDO afterSale) {
        if (!AfterSaleStatusEnum.SELLER_AGREE.getStatus().equals(afterSale.getStatus())
                || !AfterSaleWayEnum.RETURN_AND_REFUND.getWay().equals(afterSale.getWay())) return null;
        TradeOrderItemDO item = orderItemMapper.selectById(afterSale.getOrderItemId());
        if (item == null || !afterSale.getOrderId().equals(item.getOrderId())) return null;
        return orderSender(findSubOrder(item));
    }

    private static ReturnRecipient orderSender(TradeOrderSubDO origin) {
        if (origin == null || !StrUtil.isAllNotBlank(origin.getSenderName(), origin.getSenderPhone(),
                origin.getSenderProvince(), origin.getSenderCity(), origin.getSenderAddress())) return null;
        String address = Stream.of(origin.getSenderProvince(), origin.getSenderCity(),
                        origin.getSenderDistrict(), origin.getSenderAddress())
                .filter(StrUtil::isNotBlank).collect(Collectors.joining(" "));
        return new ReturnRecipient(origin.getSenderName(), origin.getSenderPhone(), address, origin.getSenderProvince(),
                origin.getSenderCity(), origin.getSenderDistrict(), origin.getSenderAddress());
    }

    @Override
    public ReturnRecipient getReturnRecipient(AfterSaleDO afterSale) {
        if (!AfterSaleStatusEnum.SELLER_AGREE.getStatus().equals(afterSale.getStatus())
                || !AfterSaleWayEnum.RETURN_AND_REFUND.getWay().equals(afterSale.getWay())) {
            return null;
        }
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSale.getId());
        if (shipment != null && shipment.getStatus() != null
                && ReturnShipmentStateMachine.canUseManualFallback(shipment.statusEnum())) {
            shipment = null;
        }
        if (shipment == null && afterSale.getReturnRecipientOverride() != null) {
            shipment = applyReturnRecipient(new AfterSaleReturnShipmentDO(), afterSale);
        }
        if (shipment == null) {
            TradeOrderItemDO item = orderItemMapper.selectById(afterSale.getOrderItemId());
            if (item == null || !afterSale.getOrderId().equals(item.getOrderId())) return null;
            TradeOrderSubDO origin = findSubOrder(item);
            Long merchantId = item.getSubOrderId() == null ? item.getMerchantId() : origin == null ? null : origin.getMerchantId();
            if (merchantId == null) return null;
            TradeMerchantLogisticsConfigDO config = origin != null && origin.getShippingCardId() != null
                    ? merchantLogisticsConfigService.getOriginConfig(origin, null)
                    : merchantLogisticsConfigService.getReturnAddressConfig(merchantId);
            if (config == null) return null;
            shipment = applyReturnSettings(new AfterSaleReturnShipmentDO(), config);
        }
        String address = Stream.of(shipment.getWarehouseProvince(), shipment.getWarehouseCity(),
                        shipment.getWarehouseDistrict(), shipment.getWarehouseAddress())
                .filter(StrUtil::isNotBlank).collect(Collectors.joining(" "));
        return new ReturnRecipient(shipment.getWarehouseName(), shipment.getWarehousePhone(), address,
                shipment.getWarehouseProvince(), shipment.getWarehouseCity(), shipment.getWarehouseDistrict(),
                shipment.getWarehouseAddress());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReturnRecipient updateReturnRecipient(Long userId, Long afterSaleId, AppAfterSaleReturnRecipientReqVO request) {
        AfterSaleDO afterSale = lockEligibleAfterSale(userId, afterSaleId);
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSaleId);
        if (shipment != null && !ReturnShipmentStateMachine.canUseManualFallback(shipment.statusEnum())) {
            throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
        }
        var address = new AfterSaleDO.ReturnAddress().setName(request.getName().trim()).setPhone(request.getPhone().trim())
                .setProvinceName(request.getProvinceName().trim()).setCityName(request.getCityName().trim())
                .setDistrictName(request.getDistrictName().trim()).setDetailAddress(request.getDetailAddress().trim());
        afterSaleMapper.updateById(new AfterSaleDO().setId(afterSaleId).setReturnRecipientOverride(address));
        afterSale.setReturnRecipientOverride(address);
        return getReturnRecipient(afterSale);
    }

    @Override
    public AfterSaleReturnShipmentDO preview(Long userId, Long afterSaleId) {
        AfterSaleDO afterSale = requireEligibleAfterSale(userId, afterSaleId);
        AfterSaleReturnShipmentDO existing = shipmentMapper.selectByAfterSaleId(afterSaleId);
        if (existing != null) {
            return ReturnShipmentStateMachine.canUseManualFallback(existing.statusEnum())
                    ? applyReturnRecipient(existing, afterSale) : existing;
        }
        TradeLogisticsAccountDO account = accountMapper.selectDefaultEnabled();
        if (account == null) throw exception(LOGISTICS_ACCOUNT_NOT_EXISTS);
        TradeOrderSubDO origin = requireSubOrder(afterSale);
        Long merchantId = origin.getMerchantId();
        TradeMerchantLogisticsConfigDO config = origin.getShippingCardId() != null
                ? merchantLogisticsConfigService.getRequiredOriginReturnConfig(origin, account)
                : merchantLogisticsConfigService.getRequiredReturnConfig(merchantId);
        MemberAddressRespDTO address = memberAddressApi.getDefaultAddress(userId).getCheckedData();
        String pickupName = address == null ? null : address.getName();
        String pickupMobile = address == null ? null : address.getMobile();
        Integer pickupAreaId = address == null ? null : address.getAreaId();
        String pickupAddress = address == null ? null : address.getDetailAddress();
        TradeOrderDO order = tradeOrderQueryService.getOrder(afterSale.getOrderId());
        // Only expose the order snapshot when it matches the selected address-book entry;
        // otherwise preview and create would refer to different pickup addresses.
        if (order != null && (address == null || (StrUtil.equals(address.getName(), order.getReceiverName())
                && StrUtil.equals(address.getMobile(), order.getReceiverMobile())
                && ObjectUtil.equal(address.getAreaId(), order.getReceiverAreaId())
                && StrUtil.equals(address.getDetailAddress(), order.getReceiverDetailAddress())))) {
            pickupName = order.getReceiverName();
            pickupMobile = order.getReceiverMobile();
            pickupAreaId = order.getReceiverAreaId();
            pickupAddress = order.getReceiverDetailAddress();
        }
        ReceiverArea pickupArea = resolveArea(pickupAreaId);
        return applyReturnRecipient(applyReturnSettings(new AfterSaleReturnShipmentDO(), config), afterSale)
                .setAfterSaleId(afterSaleId).setMerchantId(merchantId).setProvider("SF")
                .setStatus(ReturnShipmentStatusEnum.CREATING.name())
                .setAddressId(address == null ? null : address.getId())
                .setPickupName(pickupName)
                .setPickupMobile(pickupMobile)
                .setPickupAreaId(pickupAreaId)
                .setPickupAddress(pickupAddress)
                .setPickupProvince(pickupArea.province()).setPickupCity(pickupArea.city())
                .setPickupDistrict(pickupArea.district())
                .setPackageWeight(config.getDefaultWeightKg()).setEstimatedFee(estimateFee(config.getDefaultWeightKg()))
                .setFeePayer(defaultFeePayer(afterSale).name());
    }

    @Override
    public AfterSaleReturnShipmentDO create(Long userId, Long afterSaleId, AppReturnShipmentCreateReqVO request) {
        AfterSaleDO afterSale = requireEligibleAfterSale(userId, afterSaleId);
        String idempotencyKey = request.effectiveIdempotencyKey();
        if (StrUtil.isBlank(idempotencyKey)) throw exception(RETURN_SHIPMENT_APPOINTMENT_INVALID);
        if (!returnShipmentProvider.isAvailable()) {
            throw exception(RETURN_SHIPMENT_PROVIDER_UNAVAILABLE);
        }
        AfterSaleReturnShipmentDO existing = shipmentMapper.selectByAfterSaleId(afterSaleId);
        if (existing != null) {
            if (StrUtil.equals(existing.getIdempotencyKey(), idempotencyKey)) return existing;
            if (!ReturnShipmentStateMachine.canUseManualFallback(existing.statusEnum())) {
                throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
            }
        }
        MemberAddressRespDTO address = memberAddressApi.getAddress(request.getAddressId(), userId).getCheckedData();
        if (address == null || !ObjectUtil.equal(address.getUserId(), userId)) {
            throw exception(RETURN_SHIPMENT_ADDRESS_INVALID);
        }
        String pickupMobile = StrUtil.blankToDefault(request.getContactMobile(), address.getMobile());
        String pickupName = StrUtil.blankToDefault(request.getContactName(), address.getName());
        if (StrUtil.isBlank(pickupName) || StrUtil.isBlank(address.getDetailAddress())
                || StrUtil.isBlank(pickupMobile) || !pickupMobile.matches("^1\\d{10}$")) {
            throw exception(RETURN_SHIPMENT_ADDRESS_INVALID);
        }
        TradeLogisticsAccountDO account = accountMapper.selectDefaultEnabled();
        if (account == null) throw exception(LOGISTICS_ACCOUNT_NOT_EXISTS);
        TradeOrderSubDO origin = requireSubOrder(afterSale);
        Long merchantId = origin.getMerchantId();
        TradeMerchantLogisticsConfigDO config = origin.getShippingCardId() != null
                ? merchantLogisticsConfigService.getRequiredOriginReturnConfig(origin, account)
                : merchantLogisticsConfigService.getRequiredReturnConfig(merchantId);
        if (request.getPackageWeight().compareTo(new java.math.BigDecimal("50")) > 0) {
            throw exception(RETURN_SHIPMENT_WEIGHT_INVALID);
        }
        if (!validAppointment(request.getAppointmentTime())) {
            throw exception(RETURN_SHIPMENT_APPOINTMENT_INVALID);
        }
        ReceiverArea pickupArea = resolveArea(address.getAreaId());
        String providerOrderNo = "YD-RET-" + TenantContextHolder.getTenantId() + "-" + afterSaleId
                + "-" + IdUtil.fastSimpleUUID().substring(0, 12);
        AfterSaleReturnShipmentDO shipment = applyReturnSettings(new AfterSaleReturnShipmentDO(), config)
                .setAfterSaleId(afterSaleId).setMerchantId(merchantId)
                .setAccountId(account.getId()).setProvider("SF").setProviderOrderNo(providerOrderNo)
                .setStatus(ReturnShipmentStatusEnum.CREATING.name()).setIdempotencyKey(idempotencyKey)
                .setAddressId(address.getId()).setPickupName(pickupName)
                .setPickupMobile(pickupMobile)
                .setPickupAreaId(address.getAreaId()).setPickupProvince(pickupArea.province())
                .setPickupCity(pickupArea.city()).setPickupDistrict(pickupArea.district())
                .setPickupAddress(address.getDetailAddress())
                .setAppointmentTime(request.getAppointmentTime()).setPackageWeight(request.getPackageWeight())
                .setFeePayer(defaultFeePayer(afterSale).name());
        if (existing != null) {
            final AfterSaleReturnShipmentDO requestedShipment = shipment;
            AfterSaleReturnShipmentDO reserved = new TransactionTemplate(transactionManager).execute(status -> {
                preparePickup(requestedShipment, lockEligibleAfterSale(userId, afterSaleId), origin, request);
                AfterSaleReturnShipmentDO current = shipmentMapper.selectByIdForUpdate(existing.getId());
                if (current == null || !ReturnShipmentStateMachine.canUseManualFallback(current.statusEnum())) {
                    throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
                }
                AfterSaleReturnShipmentDO billing = new AfterSaleReturnShipmentDO()
                        .setMerchantId(requestedShipment.getMerchantId()).setServiceCode(requestedShipment.getServiceCode())
                        .setMonthlyCard(requestedShipment.getMonthlyCard());
                shipmentMapper.update(billing, new LambdaUpdateWrapper<AfterSaleReturnShipmentDO>()
                        .eq(AfterSaleReturnShipmentDO::getId, current.getId())
                        .set(AfterSaleReturnShipmentDO::getAccountId, requestedShipment.getAccountId())
                        .set(AfterSaleReturnShipmentDO::getProvider, requestedShipment.getProvider())
                        .set(AfterSaleReturnShipmentDO::getProviderOrderNo, requestedShipment.getProviderOrderNo())
                        .set(AfterSaleReturnShipmentDO::getWaybillNo, null)
                        .set(AfterSaleReturnShipmentDO::getStatus, requestedShipment.getStatus())
                        .set(AfterSaleReturnShipmentDO::getIdempotencyKey, requestedShipment.getIdempotencyKey())
                        .set(AfterSaleReturnShipmentDO::getAddressId, requestedShipment.getAddressId())
                        .set(AfterSaleReturnShipmentDO::getPickupName, requestedShipment.getPickupName())
                        .set(AfterSaleReturnShipmentDO::getPickupMobile, requestedShipment.getPickupMobile())
                        .set(AfterSaleReturnShipmentDO::getPickupAreaId, requestedShipment.getPickupAreaId())
                        .set(AfterSaleReturnShipmentDO::getPickupProvince, requestedShipment.getPickupProvince())
                        .set(AfterSaleReturnShipmentDO::getPickupCity, requestedShipment.getPickupCity())
                        .set(AfterSaleReturnShipmentDO::getPickupDistrict, requestedShipment.getPickupDistrict())
                        .set(AfterSaleReturnShipmentDO::getPickupAddress, requestedShipment.getPickupAddress())
                        .set(AfterSaleReturnShipmentDO::getWarehouseName, requestedShipment.getWarehouseName())
                        .set(AfterSaleReturnShipmentDO::getWarehousePhone, requestedShipment.getWarehousePhone())
                        .set(AfterSaleReturnShipmentDO::getWarehouseProvince, requestedShipment.getWarehouseProvince())
                        .set(AfterSaleReturnShipmentDO::getWarehouseCity, requestedShipment.getWarehouseCity())
                        .set(AfterSaleReturnShipmentDO::getWarehouseDistrict, requestedShipment.getWarehouseDistrict())
                        .set(AfterSaleReturnShipmentDO::getWarehouseAddress, requestedShipment.getWarehouseAddress())
                        .set(AfterSaleReturnShipmentDO::getAppointmentTime, requestedShipment.getAppointmentTime())
                        .set(AfterSaleReturnShipmentDO::getPackageWeight, requestedShipment.getPackageWeight())
                        .set(AfterSaleReturnShipmentDO::getFeePayer, requestedShipment.getFeePayer())
                        .set(AfterSaleReturnShipmentDO::getEstimatedFee, requestedShipment.getEstimatedFee())
                        .set(AfterSaleReturnShipmentDO::getActualFee, null)
                        .set(AfterSaleReturnShipmentDO::getRefundDeductedFee, null)
                        .set(AfterSaleReturnShipmentDO::getErrorCode, null)
                        .set(AfterSaleReturnShipmentDO::getErrorMessage, null)
                        .set(AfterSaleReturnShipmentDO::getProviderResponse, null)
                        .set(AfterSaleReturnShipmentDO::getLastSyncTime, null)
                        .set(AfterSaleReturnShipmentDO::getCancelledTime, null)
                        .set(AfterSaleReturnShipmentDO::getDeliveredTime, null));
                requestedShipment.setId(current.getId());
                return requestedShipment;
            });
            shipment = reserved;
        } else {
            final AfterSaleReturnShipmentDO requestedShipment = shipment;
            try {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    preparePickup(requestedShipment, lockEligibleAfterSale(userId, afterSaleId), origin, request);
                    shipmentMapper.insert(requestedShipment);
                });
            } catch (DuplicateKeyException exception) {
                AfterSaleReturnShipmentDO latest = shipmentMapper.selectByAfterSaleId(afterSaleId);
                if (latest != null && StrUtil.equals(latest.getIdempotencyKey(), idempotencyKey)) return latest;
                throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
            }
        }
        try {
            ReturnShipmentProvider.Result result = returnShipmentProvider.create(shipment);
            shipment.setProviderOrderNo(result.providerOrderNo()).setWaybillNo(result.waybillNo())
                    .setStatus(result.status()).setProviderResponse(StrUtil.maxLength(result.response(), 20_000))
                    .setEstimatedFee(result.estimatedFee() == null ? shipment.getEstimatedFee() : result.estimatedFee())
                    .setActualFee(result.actualFee()).setLastSyncTime(LocalDateTime.now());
        } catch (SfApiException exception) {
            shipment.setStatus(exception.isUnknownResult() ? ReturnShipmentStatusEnum.UNKNOWN.name()
                    : ReturnShipmentStatusEnum.CREATE_FAILED.name())
                    .setErrorCode(exception.getCode()).setErrorMessage(StrUtil.maxLength(exception.getMessage(), 500));
        } catch (RuntimeException exception) {
            shipment.setStatus(ReturnShipmentStatusEnum.UNKNOWN.name()).setErrorCode("PROVIDER_UNKNOWN")
                    .setErrorMessage("服务商响应未知，请等待系统查询或使用人工寄回");
        }
        return persistCreateResult(shipment);
    }

    @Override
    public AfterSaleReturnShipmentDO get(Long userId, Long afterSaleId) {
        requireAfterSaleOwner(userId, afterSaleId);
        return shipmentMapper.selectByAfterSaleId(afterSaleId);
    }

    @Override
    public AfterSaleReturnShipmentDO getAdminShipment(Long afterSaleId) {
        return shipmentMapper.selectByAfterSaleId(afterSaleId);
    }

    @Override
    public List<AfterSaleReturnTraceDO> getTraces(Long userId, Long afterSaleId) {
        return loadBuyerTraces(userId, afterSaleId, TraceQuery.BACKGROUND);
    }

    @Override
    public List<AfterSaleReturnTraceDO> queryBuyerTraces(Long userId, Long afterSaleId) {
        return loadBuyerTraces(userId, afterSaleId, TraceQuery.BUYER);
    }

    private List<AfterSaleReturnTraceDO> loadBuyerTraces(Long userId, Long afterSaleId, TraceQuery query) {
        AfterSaleDO afterSale = requireAfterSaleOwner(userId, afterSaleId);
        if (hasManualReturnWaybill(afterSale)) {
            return queryManualReturnTraces(afterSale, query == TraceQuery.BUYER);
        }
        syncProviderTraces(afterSaleId, query);
        return getAdminTraces(afterSaleId);
    }

    @Override
    public List<AfterSaleReturnTraceDO> getAdminTraces(Long afterSaleId) {
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSaleId);
        return shipment == null ? List.of() : traceMapper.selectListByShipmentId(shipment.getId());
    }

    @Override
    public void cancel(Long userId, Long afterSaleId) {
        requireAfterSaleOwner(userId, afterSaleId);
        cancelPickup(afterSaleId);
    }

    @Override
    public void cancelAdmin(Long afterSaleId) {
        cancelPickup(afterSaleId);
    }

    private void cancelPickup(Long afterSaleId) {
        if (!returnShipmentProvider.isAvailable()) {
            throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
        }
        AfterSaleReturnShipmentDO shipment = markCancelRequested(afterSaleId);
        LambdaUpdateWrapper<AfterSaleReturnShipmentDO> result = new LambdaUpdateWrapper<AfterSaleReturnShipmentDO>()
                .eq(AfterSaleReturnShipmentDO::getId, shipment.getId())
                .eq(AfterSaleReturnShipmentDO::getProviderOrderNo, shipment.getProviderOrderNo())
                .eq(AfterSaleReturnShipmentDO::getStatus, ReturnShipmentStatusEnum.CANCEL_REQUESTED.name());
        try {
            returnShipmentProvider.cancel(shipment);
        } catch (RuntimeException ex) {
            shipmentMapper.update(null, result.set(AfterSaleReturnShipmentDO::getStatus, ReturnShipmentStatusEnum.UNKNOWN.name())
                    .set(AfterSaleReturnShipmentDO::getErrorCode, "CANCEL_UNKNOWN")
                    .set(AfterSaleReturnShipmentDO::getErrorMessage, StrUtil.maxLength(ex.getMessage(), 500)));
            log.warn("[cancelPickup][售后 {} 退货运单 {} 撤单未确认]", afterSaleId, shipment.getId(), ex);
            throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
        }
        int updated = shipmentMapper.update(null, result
                .set(AfterSaleReturnShipmentDO::getStatus, ReturnShipmentStatusEnum.CANCELLED.name())
                .set(AfterSaleReturnShipmentDO::getCancelledTime, LocalDateTime.now())
                .set(AfterSaleReturnShipmentDO::getErrorCode, null)
                .set(AfterSaleReturnShipmentDO::getErrorMessage, null));
        if (updated != 1) {
            throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
        }
    }

    @Override
    public AfterSaleReturnShipmentDO retry(Long afterSaleId) {
        if (!returnShipmentProvider.isAvailable()) {
            throw exception(RETURN_SHIPMENT_PROVIDER_UNAVAILABLE);
        }
        AfterSaleDO afterSale = afterSaleMapper.selectById(afterSaleId);
        if (afterSale == null || !ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())
                || !ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        AfterSaleReturnShipmentDO shipment = markRetryCreating(afterSaleId);
        try {
            ReturnShipmentProvider.Result result = returnShipmentProvider.create(shipment);
            shipment.setProviderOrderNo(result.providerOrderNo()).setWaybillNo(result.waybillNo())
                    .setStatus(result.status()).setProviderResponse(StrUtil.maxLength(result.response(), 20_000))
                    .setEstimatedFee(result.estimatedFee() == null ? shipment.getEstimatedFee() : result.estimatedFee())
                    .setActualFee(result.actualFee()).setLastSyncTime(LocalDateTime.now());
        } catch (SfApiException ex) {
            shipment.setStatus(ex.isUnknownResult() ? ReturnShipmentStatusEnum.UNKNOWN.name()
                    : ReturnShipmentStatusEnum.CREATE_FAILED.name()).setErrorCode(ex.getCode())
                    .setErrorMessage(StrUtil.maxLength(ex.getMessage(), 500));
        } catch (RuntimeException ex) {
            shipment.setStatus(ReturnShipmentStatusEnum.UNKNOWN.name()).setErrorCode("PROVIDER_UNKNOWN")
                    .setErrorMessage("服务商响应未知，请等待系统查询或使用人工寄回");
        }
        return persistCreateResult(shipment);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void recoverUnknown(Long returnShipmentId) {
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByIdForUpdate(returnShipmentId);
        if (shipment == null || !ReturnShipmentStatusEnum.UNKNOWN.name().equals(shipment.getStatus())
                || !returnShipmentProvider.isAvailable()) {
            return;
        }
        try {
            ReturnShipmentProvider.Result result = returnShipmentProvider.query(shipment);
            if (result == null || StrUtil.isBlank(result.waybillNo())) {
                return;
            }
            // Order-result query confirms the waybill only. Keep the shipment in UNKNOWN until
            // an official route push/query supplies a real logistics event.
            shipment.setProviderOrderNo(StrUtil.blankToDefault(result.providerOrderNo(), shipment.getProviderOrderNo()))
                    .setWaybillNo(StrUtil.blankToDefault(result.waybillNo(), shipment.getWaybillNo()))
                    .setStatus(ReturnShipmentStatusEnum.UNKNOWN.name())
                    .setProviderResponse(StrUtil.maxLength(result.response(), 20_000))
                    .setEstimatedFee(result.estimatedFee() == null ? shipment.getEstimatedFee() : result.estimatedFee())
                    .setActualFee(result.actualFee())
                    .setLastSyncTime(LocalDateTime.now()).setErrorCode(null).setErrorMessage(null);
            shipmentMapper.updateById(shipment);
            returnShipmentProvider.registerRoutes(shipment);
            syncProviderTraces(shipment.getAfterSaleId(), TraceQuery.BACKGROUND);
        } catch (SfApiException exception) {
            log.warn("[recoverUnknown][query return shipment {} failed: {}]", returnShipmentId,
                    exception.getMessage());
        } catch (RuntimeException exception) {
            log.warn("[recoverUnknown][query return shipment {} failed]", returnShipmentId, exception);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void manualDelivery(Long operatorId, Long afterSaleId, AfterSaleReturnShipmentManualReqVO request) {
        Long logisticsId = request.getLogisticsId();
        String logisticsNo = request.getLogisticsNo().trim();
        boolean correction = request.getPreviousLogisticsNo() != null;
        AfterSaleDO afterSale = afterSaleMapper.selectByIdForUpdate(afterSaleId);
        if (afterSale == null) throw exception(AFTER_SALE_NOT_FOUND);
        if (correction) {
            if (!AfterSaleStatusEnum.BUYER_DELIVERY.getStatus().equals(afterSale.getStatus())
                    || StrUtil.isBlank(afterSale.getLogisticsNo()) || StrUtil.isBlank(request.getCorrectionReason())
                    || !ObjectUtil.equal(afterSale.getLogisticsId(), request.getPreviousLogisticsId())
                    || !afterSale.getLogisticsNo().equals(request.getPreviousLogisticsNo())) {
                throw exception(RETURN_SHIPMENT_CORRECTION_INVALID);
            }
        } else if (!AfterSaleStatusEnum.SELLER_AGREE.getStatus().equals(afterSale.getStatus())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        if (!ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSaleId);
        if (shipment != null) shipment = shipmentMapper.selectByIdForUpdate(shipment.getId());
        if (!ReturnShipmentStateMachine.canUseManualFallback(shipment == null ? null : shipment.statusEnum())) {
            throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
        }
        var express = deliveryExpressService.validateDeliveryExpress(logisticsId);
        if (express != null && "SF".equalsIgnoreCase(express.getCode())) {
            throw exception(LOGISTICS_SF_MANUAL_DELIVERY_NOT_ALLOWED);
        }
        int nextStatus = AfterSaleStatusEnum.BUYER_DELIVERY.getStatus();
        AfterSaleDO update = new AfterSaleDO().setStatus(nextStatus).setLogisticsId(logisticsId).setLogisticsNo(logisticsNo);
        if (!correction) {
            update.setDeliveryTime(LocalDateTime.now());
        } else if (ObjectUtil.equal(logisticsId, afterSale.getLogisticsId()) && logisticsNo.equals(afterSale.getLogisticsNo())) {
            return;
        }
        afterSaleMapper.updateByIdAndStatus(afterSaleId, afterSale.getStatus(), update);
        String content = correction ? StrUtil.format("更正退货运单：{} / {} → {} / {}，原因：{}", afterSale.getLogisticsId(),
                afterSale.getLogisticsNo(), logisticsId, logisticsNo, request.getCorrectionReason().trim())
                : StrUtil.format("补录退货运单：{} / {}", logisticsId, logisticsNo);
        afterSaleLogService.createAfterSaleLog(new AfterSaleLogCreateReqBO().setUserId(operatorId)
                .setUserType(UserTypeEnum.ADMIN.getValue()).setAfterSaleId(afterSaleId)
                .setBeforeStatus(afterSale.getStatus()).setAfterStatus(nextStatus).setContent(content)
                .setOperateType((correction ? AfterSaleOperateTypeEnum.ADMIN_CORRECT_DELIVERY
                        : AfterSaleOperateTypeEnum.ADMIN_MANUAL_DELIVERY).getType()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyRefundDeduction(AfterSaleDO afterSale) {
        AfterSaleReturnShipmentDO current = shipmentMapper.selectByAfterSaleId(afterSale.getId());
        if (current == null || !ReturnShipmentFeePayerEnum.BUYER_DEDUCT_REFUND.name().equals(current.getFeePayer())) {
            return;
        }
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByIdForUpdate(current.getId());
        if (shipment == null || shipment.getRefundDeductedFee() != null) {
            return;
        }
        if (shipment.getActualFee() == null) {
            if (!returnShipmentProvider.isAvailable()) {
                throw exception(RETURN_SHIPMENT_REFUND_FEE_NOT_READY);
            }
            try {
                ReturnShipmentProvider.Result result = returnShipmentProvider.query(shipment);
                if (result != null) {
                    if (result.actualFee() != null) shipment.setActualFee(result.actualFee());
                    if (result.estimatedFee() != null) shipment.setEstimatedFee(result.estimatedFee());
                    if (StrUtil.isNotBlank(result.response())) {
                        shipment.setProviderResponse(StrUtil.maxLength(result.response(), 20_000));
                    }
                    shipment.setLastSyncTime(LocalDateTime.now());
                    shipmentMapper.updateById(shipment);
                }
            } catch (RuntimeException exception) {
                log.warn("[applyRefundDeduction][query actual fee for return shipment {} failed]",
                        shipment.getId(), exception);
            }
            if (shipment.getActualFee() == null) {
                throw exception(RETURN_SHIPMENT_REFUND_FEE_NOT_READY);
            }
        }
        int refundPrice = afterSale.getRefundPrice() == null ? 0 : afterSale.getRefundPrice();
        if (shipment.getActualFee() > refundPrice) {
            throw exception(RETURN_SHIPMENT_REFUND_FEE_EXCEEDS_REFUND);
        }
        shipment.setRefundDeductedFee(shipment.getActualFee());
        shipmentMapper.updateById(shipment);
        afterSale.setRefundPrice(refundPrice - shipment.getActualFee());
        afterSaleMapper.updateById(new AfterSaleDO().setId(afterSale.getId())
                .setRefundPrice(afterSale.getRefundPrice()));
    }

    @Override
    public void syncStatus(Long returnShipmentId, String status, String eventId, String description,
                           String location) {
        syncStatus(returnShipmentId, status, eventId, description, location, null);
    }

    @Override
    public void syncStatus(Long returnShipmentId, String status, String eventId, String description,
                           String location, LocalDateTime occurredTime) {
        if (StrUtil.isBlank(eventId) || StrUtil.isBlank(status)) {
            log.warn("[syncStatus][missing event id or status for shipment {}]", returnShipmentId);
            return;
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByIdForUpdate(returnShipmentId);
            if (shipment == null || traceMapper.existsByEventId(returnShipmentId, eventId)) return;
            ReturnShipmentStatusEnum next;
            try {
                next = ReturnShipmentStatusEnum.valueOf(status);
            } catch (IllegalArgumentException | NullPointerException ex) {
                log.warn("[syncStatus][unknown status {} for shipment {}]", status, returnShipmentId);
                return;
            }
            ReturnShipmentStatusEnum current = shipment.statusEnum();
            AfterSaleReturnTraceDO trace = new AfterSaleReturnTraceDO().setReturnShipmentId(returnShipmentId)
                    .setProvider(shipment.getProvider()).setStatus(status).setEventId(eventId)
                    .setDescription(description).setLocation(location)
                    .setOccurredTime(occurredTime == null ? LocalDateTime.now() : occurredTime);
            // Persist every unique official route, including later scans that remain in the
            // same lifecycle state or arrive out of order. Only advance the summary state.
            traceMapper.insert(trace);
            boolean stateAdvances = current == next || ReturnShipmentStateMachine.canTransition(current, next);
            if (!stateAdvances) {
                shipment.setLastSyncTime(LocalDateTime.now());
                shipmentMapper.updateById(shipment);
                return;
            }
            boolean changedStatus = current != next;
            shipment.setStatus(status).setLastSyncTime(LocalDateTime.now());
            if (changedStatus && next == ReturnShipmentStatusEnum.DELIVERED) {
                shipment.setDeliveredTime(occurredTime == null ? LocalDateTime.now() : occurredTime);
            }
            shipmentMapper.updateById(shipment);
            if (next == ReturnShipmentStatusEnum.PICKED_UP || next == ReturnShipmentStatusEnum.IN_TRANSIT
                    || next == ReturnShipmentStatusEnum.DELIVERED) {
                AfterSaleDO afterSale = afterSaleMapper.selectById(shipment.getAfterSaleId());
                if (afterSale != null && ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())) {
                    afterSaleMapper.updateByIdAndStatus(afterSale.getId(), AfterSaleStatusEnum.SELLER_AGREE.getStatus(),
                            new AfterSaleDO().setStatus(AfterSaleStatusEnum.BUYER_DELIVERY.getStatus())
                                    .setDeliveryTime(LocalDateTime.now()));
                }
            }
        });
    }

    @Override
    public boolean syncStatusByProviderRefs(String providerOrderNo, String waybillNo, String status, String eventId,
                                            String description, String location, Long tenantId) {
        return syncStatusByProviderRefs(providerOrderNo, waybillNo, status, eventId, description, location, tenantId,
                null);
    }

    @Override
    public boolean syncStatusByProviderRefs(String providerOrderNo, String waybillNo, String status, String eventId,
                                            String description, String location, Long tenantId,
                                            LocalDateTime occurredTime) {
        String normalizedStatus = normalizeProviderStatus(status);
        if (StrUtil.isBlank(normalizedStatus)) return false;
        // Resolve the tenant from the persisted shipment first. The callback body is
        // supplied by an external provider and must not be allowed to select an
        // arbitrary tenant before the shipment has been identified.
        Long resolvedTenantId = tenantId != null ? tenantId : parseTenantId(providerOrderNo);
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByProviderRefs(providerOrderNo, waybillNo,
                resolvedTenantId);
        if (shipment == null) return false;
        if (resolvedTenantId == null || ObjectUtil.notEqual(shipment.getTenantId(), resolvedTenantId)) {
            return false;
        }
        // 早到的推送可能先于运单号落库，但已落库的两个编号不能与推送冲突。
        if (conflictingReference(providerOrderNo, shipment.getProviderOrderNo())
                || conflictingReference(waybillNo, shipment.getWaybillNo())) {
            log.warn("[syncStatusByProviderRefs][顺丰回调与退货运单 {} 的编号不一致]", shipment.getId());
            return false;
        }
        TenantUtils.execute(shipment.getTenantId(),
                () -> syncStatus(shipment.getId(), normalizedStatus, eventId, description, location, occurredTime));
        return true;
    }

    private static boolean conflictingReference(String incoming, String stored) {
        return StrUtil.isNotBlank(incoming) && StrUtil.isNotBlank(stored) && !incoming.equals(stored);
    }

    static String normalizeManualTrackStatus(String description) {
        if (StrUtil.isBlank(description)) return ReturnShipmentStatusEnum.IN_TRANSIT.name();
        String value = description.trim();
        if (value.contains("签收") || value.contains("已送达")) {
            return ReturnShipmentStatusEnum.DELIVERED.name();
        }
        if (value.contains("问题件") || value.contains("异常") || value.contains("拒收") || value.contains("退回")) {
            return ReturnShipmentStatusEnum.EXCEPTION.name();
        }
        if (value.contains("已揽收") || value.contains("已揽件") || value.contains("快件揽收")) {
            return ReturnShipmentStatusEnum.PICKED_UP.name();
        }
        return ReturnShipmentStatusEnum.IN_TRANSIT.name();
    }

    /** Maps common SF route opCodes to the internal forward-only state machine. */
    static String normalizeProviderStatus(String status) {
        if (StrUtil.isBlank(status)) return null;
        String value = status.trim().toUpperCase();
        try {
            return ReturnShipmentStatusEnum.valueOf(value).name();
        } catch (IllegalArgumentException ignored) {
            // Continue with SF's route code/name aliases.
        }
        return switch (value) {
            case "10", "50", "已收件", "收件", "揽收", "快件揽收", "已揽收" -> ReturnShipmentStatusEnum.PICKED_UP.name();
            case "2", "3", "在途中", "运输中", "派送中" -> ReturnShipmentStatusEnum.IN_TRANSIT.name();
            case "4", "80", "已签收", "签收" -> ReturnShipmentStatusEnum.DELIVERED.name();
            case "5", "问题件", "异常", "拒收" -> ReturnShipmentStatusEnum.EXCEPTION.name();
            default -> ReturnShipmentStatusEnum.UNKNOWN.name();
        };
    }

    /**
     * Our provider order id embeds the tenant as a routing hint for callbacks
     * that do not echo tenant metadata. It is only used to narrow the lookup;
     * the returned row is still checked by the normal tenant-aware mapper.
     */
    private static Long parseTenantId(String providerOrderNo) {
        if (StrUtil.isBlank(providerOrderNo)) return null;
        String[] parts = providerOrderNo.split("-");
        if (parts.length < 4 || !"YD".equals(parts[0]) || !"RET".equals(parts[1])) return null;
        try {
            long tenantId = Long.parseLong(parts[2]);
            return tenantId > 0 ? tenantId : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static boolean validAppointment(LocalDateTime time) {
        return time != null && time.isAfter(LocalDateTime.now()) && time.getHour() >= 9 && time.getHour() < 20
                && time.getMinute() == 0 && time.getSecond() == 0 && time.getNano() == 0;
    }

    private void preparePickup(AfterSaleReturnShipmentDO shipment, AfterSaleDO afterSale, TradeOrderSubDO origin,
                               AppReturnShipmentCreateReqVO request) {
        if (request.getReturnDescription() != null || request.getReturnMediaUrls() != null) {
            afterSaleMapper.updateById(new AfterSaleDO().setId(afterSale.getId())
                    .setReturnDescription(request.getReturnDescription()).setReturnMediaUrls(request.getReturnMediaUrls()));
        }
        AppAfterSaleReturnRecipientReqVO draft = request.getReturnRecipient();
        if (draft != null) {
            shipment.setWarehouseName(draft.getName().trim()).setWarehousePhone(draft.getPhone().trim())
                    .setWarehouseProvince(draft.getProvinceName().trim()).setWarehouseCity(draft.getCityName().trim())
                    .setWarehouseDistrict(draft.getDistrictName().trim()).setWarehouseAddress(draft.getDetailAddress().trim());
            return;
        }
        ReturnRecipient sender = orderSender(origin);
        if (sender == null || afterSale.getReturnRecipientOverride() != null) {
            applyReturnRecipient(shipment, afterSale);
            return;
        }
        shipment.setWarehouseName(sender.name()).setWarehousePhone(sender.phone())
                .setWarehouseProvince(sender.provinceName()).setWarehouseCity(sender.cityName())
                .setWarehouseDistrict(sender.districtName()).setWarehouseAddress(sender.detailAddress());
    }

    private AfterSaleDO lockEligibleAfterSale(Long userId, Long afterSaleId) {
        AfterSaleDO afterSale = afterSaleMapper.selectByIdForUpdate(afterSaleId);
        if (afterSale == null || !ObjectUtil.equal(afterSale.getUserId(), userId)) throw exception(AFTER_SALE_NOT_FOUND);
        if (!ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())
                || !ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        return afterSale;
    }

    private AfterSaleDO requireEligibleAfterSale(Long userId, Long afterSaleId) {
        AfterSaleDO afterSale = requireAfterSaleOwner(userId, afterSaleId);
        if (!ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())
                || !ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        return afterSale;
    }

    private AfterSaleDO requireAfterSaleOwner(Long userId, Long afterSaleId) {
        AfterSaleDO afterSale = afterSaleMapper.selectByIdAndUserId(afterSaleId, userId);
        if (afterSale == null) throw exception(AFTER_SALE_NOT_FOUND);
        return afterSale;
    }

    private ReturnShipmentFeePayerEnum defaultFeePayer(AfterSaleDO afterSale) {
        return returnShipmentFeePolicy.resolve(afterSale);
    }

    private TradeOrderSubDO requireSubOrder(AfterSaleDO afterSale) {
        TradeOrderItemDO item = afterSale.getOrderItemId() == null ? null : orderItemMapper.selectById(afterSale.getOrderItemId());
        TradeOrderSubDO origin = item != null && afterSale.getOrderId().equals(item.getOrderId()) ? findSubOrder(item) : null;
        if (origin == null || origin.getMerchantId() == null) throw exception(TRADE_MERCHANT_LOGISTICS_CONFIG_NOT_EXISTS, afterSale.getId());
        return origin;
    }

    private TradeOrderSubDO findSubOrder(TradeOrderItemDO item) {
        var subOrder = item.getSubOrderId() == null ? null : orderSubMapper.selectById(item.getSubOrderId());
        return subOrder != null && item.getOrderId().equals(subOrder.getOrderId()) ? subOrder : null;
    }

    static AfterSaleReturnShipmentDO applyReturnSettings(AfterSaleReturnShipmentDO shipment,
                                                         TradeMerchantLogisticsConfigDO config) {
        shipment.setServiceCode(config.getServiceCode()).setMonthlyCard(config.getMonthlyCard());
        if (Boolean.FALSE.equals(config.getReturnSameAsSender())) {
            return shipment.setWarehouseName(config.getReturnName()).setWarehousePhone(config.getReturnPhone())
                    .setWarehouseProvince(config.getReturnProvince()).setWarehouseCity(config.getReturnCity())
                    .setWarehouseDistrict(config.getReturnDistrict()).setWarehouseAddress(config.getReturnAddress());
        }
        return shipment.setWarehouseName(config.getSenderName()).setWarehousePhone(config.getSenderPhone())
                .setWarehouseProvince(config.getSenderProvince()).setWarehouseCity(config.getSenderCity())
                .setWarehouseDistrict(config.getSenderDistrict()).setWarehouseAddress(config.getSenderAddress());
    }

    private static AfterSaleReturnShipmentDO applyReturnRecipient(AfterSaleReturnShipmentDO shipment, AfterSaleDO afterSale) {
        AfterSaleDO.ReturnAddress address = afterSale.getReturnRecipientOverride();
        if (address == null) return shipment;
        return shipment.setWarehouseName(address.getName()).setWarehousePhone(address.getPhone())
                .setWarehouseProvince(address.getProvinceName()).setWarehouseCity(address.getCityName())
                .setWarehouseDistrict(address.getDistrictName()).setWarehouseAddress(address.getDetailAddress());
    }

    private Integer estimateFee(java.math.BigDecimal weight) {
        if (weight == null || estimatedFeePerKg == null || estimatedFeePerKg <= 0) return null;
        return weight.multiply(java.math.BigDecimal.valueOf(estimatedFeePerKg)).setScale(0, java.math.RoundingMode.UP).intValue();
    }

    @Override
    public AdminTraceResult refreshAdminTraces(Long afterSaleId) {
        AfterSaleDO afterSale = afterSaleMapper.selectById(afterSaleId);
        if (afterSale == null) throw exception(AFTER_SALE_NOT_FOUND);
        if (hasManualReturnWaybill(afterSale)) {
            return new AdminTraceResult(queryManualReturnTraces(afterSale, true), null);
        }
        String emptyReason = syncProviderTraces(afterSaleId, TraceQuery.ADMIN);
        List<AfterSaleReturnTraceDO> saved = getAdminTraces(afterSaleId);
        return new AdminTraceResult(saved, saved.isEmpty() ? emptyReason : null);
    }

    private boolean hasManualReturnWaybill(AfterSaleDO afterSale) {
        if (StrUtil.isBlank(afterSale.getLogisticsNo()) || afterSale.getLogisticsId() == null) return false;
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSale.getId());
        return shipment == null || ReturnShipmentStateMachine.canUseManualFallback(shipment.statusEnum());
    }

    private List<AfterSaleReturnTraceDO> queryManualReturnTraces(AfterSaleDO afterSale, boolean reportFailure) {
        var express = deliveryExpressService.validateDeliveryExpress(afterSale.getLogisticsId());
        TradeOrderDO order = tradeOrderQueryService.getOrder(afterSale.getOrderId());
        String contactMobile = order == null ? null : order.getReceiverMobile();
        try {
            return tradeOrderQueryService.getExpressTrackList(express.getCode(), afterSale.getLogisticsNo(), contactMobile)
                    .stream().map(track -> new AfterSaleReturnTraceDO()
                            .setStatus(normalizeManualTrackStatus(track.getContent()))
                            .setOccurredTime(track.getTime()).setDescription(track.getContent())).toList();
        } catch (RuntimeException cause) {
            log.warn("[queryManualReturnTraces][售后 {} 退货物流查询失败]", afterSale.getId(), cause);
            if (reportFailure) throw exception(RETURN_SHIPMENT_TRACE_QUERY_FAILED);
            return List.of();
        }
    }

    private enum TraceQuery { BACKGROUND, BUYER, ADMIN }

    private String syncProviderTraces(Long afterSaleId, TraceQuery query) {
        AfterSaleReturnShipmentDO shipment = shipmentMapper.selectByAfterSaleId(afterSaleId);
        if (shipment == null || StrUtil.isBlank(shipment.getWaybillNo())) return "未找到有效退货运单";
        if (query != TraceQuery.ADMIN && shipment.getLastSyncTime() != null
                && shipment.getLastSyncTime().isAfter(LocalDateTime.now().minusMinutes(5))
                && !traceMapper.selectListByShipmentId(shipment.getId()).isEmpty()) return null;
        if (!returnShipmentProvider.isAvailable()) {
            if (query != TraceQuery.BACKGROUND) throw exception(RETURN_SHIPMENT_TRACE_QUERY_FAILED);
            return null;
        }
        ReturnShipmentProvider.TraceResult result;
        try {
            result = returnShipmentProvider.queryTraces(shipment);
        } catch (RuntimeException ex) {
            String code = ex instanceof SfApiException sf ? sf.getCode() : ex.getClass().getSimpleName();
            log.warn("[syncProviderTraces][售后 {} 退货运单 {} 路由查询或解析失败，来源 {}，错误码 {}]",
                    afterSaleId, shipment.getId(), query, code);
            if (query != TraceQuery.BACKGROUND) throw exception(RETURN_SHIPMENT_TRACE_QUERY_FAILED);
            return null;
        }
        List<ReturnShipmentProvider.Trace> routes = result.traces();
        if (routes.isEmpty()) return result.emptyReason();
        log.info("[syncProviderTraces][售后 {} 退货运单 {} 解析到 {} 条轨迹，来源 {}]",
                afterSaleId, shipment.getId(), routes.size(), query);
        try {
            for (ReturnShipmentProvider.Trace trace : routes) {
                syncStatus(shipment.getId(), trace.status(), trace.eventId(), trace.description(), trace.location(),
                        trace.occurredTime());
            }
        } catch (RuntimeException ex) {
            log.warn("[syncProviderTraces][售后 {} 退货运单 {} 轨迹保存失败，来源 {}]", afterSaleId, shipment.getId(), query, ex);
            if (query != TraceQuery.BACKGROUND) throw exception(RETURN_SHIPMENT_TRACE_QUERY_FAILED);
        }
        return null;
    }

    private AfterSaleReturnShipmentDO markCancelRequested(Long afterSaleId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            AfterSaleReturnShipmentDO current = shipmentMapper.selectByAfterSaleId(afterSaleId);
            AfterSaleReturnShipmentDO shipment = current == null ? null : shipmentMapper.selectByIdForUpdate(current.getId());
            if (shipment == null) {
                throw exception(RETURN_SHIPMENT_CANCEL_NOT_ALLOWED);
            }
            LocalDateTime now = LocalDateTime.now();
            if (shipment.statusEnum() == ReturnShipmentStatusEnum.CANCEL_REQUESTED) {
                if (shipment.getUpdateTime() == null || shipment.getUpdateTime().isAfter(now.minusMinutes(CANCEL_REQUEST_TIMEOUT_MINUTES))) {
                    throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
                }
            } else if (!ReturnShipmentStateMachine.canCancel(shipment.statusEnum())) {
                throw exception(RETURN_SHIPMENT_CANCEL_NOT_ALLOWED);
            }
            if (StrUtil.isBlank(shipment.getProviderOrderNo())) {
                throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
            }
            shipment.setStatus(ReturnShipmentStatusEnum.CANCEL_REQUESTED.name());
            if (shipmentMapper.update(null, new LambdaUpdateWrapper<AfterSaleReturnShipmentDO>()
                    .eq(AfterSaleReturnShipmentDO::getId, shipment.getId())
                    .set(AfterSaleReturnShipmentDO::getStatus, shipment.getStatus())
                    .set(AfterSaleReturnShipmentDO::getUpdateTime, now)) != 1) {
                throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
            }
            return shipment;
        });
    }

    private AfterSaleReturnShipmentDO markRetryCreating(Long afterSaleId) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            AfterSaleDO afterSale = afterSaleMapper.selectByIdForUpdate(afterSaleId);
            if (afterSale == null || !ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())
                    || !ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay())) {
                throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
            }
            AfterSaleReturnShipmentDO current = shipmentMapper.selectByAfterSaleId(afterSaleId);
            AfterSaleReturnShipmentDO shipment = current == null ? null : shipmentMapper.selectByIdForUpdate(current.getId());
            if (shipment == null || !ReturnShipmentStatusEnum.CREATE_FAILED.name().equals(shipment.getStatus())) {
                throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
            }
            applyReturnRecipient(shipment, afterSale);
            // A retry must use a fresh provider order number. Reusing the failed
            // provider reference can be interpreted as a duplicate create request
            // by the carrier and makes the result impossible to reconcile safely.
            String providerOrderNo = "YD-RET-" + TenantContextHolder.getTenantId() + "-" + afterSaleId
                    + "-" + IdUtil.fastSimpleUUID().substring(0, 12);
            shipment.setProviderOrderNo(providerOrderNo).setWaybillNo(null)
                    .setStatus(ReturnShipmentStatusEnum.CREATING.name()).setErrorCode(null).setErrorMessage(null)
                    .setProviderResponse(null).setActualFee(null).setRefundDeductedFee(null)
                    .setLastSyncTime(null).setCancelledTime(null).setDeliveredTime(null);
            shipmentMapper.updateById(shipment);
            return shipment;
        });
    }

    private AfterSaleReturnShipmentDO persistCreateResult(AfterSaleReturnShipmentDO shipment) {
        // 下单和重试的迟到响应不能覆盖撤单结果、物流推进或同一行的新预约。
        int updated = shipmentMapper.update(shipment, new LambdaUpdateWrapper<AfterSaleReturnShipmentDO>()
                .eq(AfterSaleReturnShipmentDO::getId, shipment.getId())
                .eq(AfterSaleReturnShipmentDO::getProviderOrderNo, shipment.getProviderOrderNo())
                .eq(AfterSaleReturnShipmentDO::getStatus, ReturnShipmentStatusEnum.CREATING.name()));
        if (updated == 1) {
            return shipment;
        }
        // 揽收推送可能先于下单回执到达，只补齐同一次预约的运单号，不回退物流状态。
        if (StrUtil.isNotBlank(shipment.getWaybillNo())) {
            shipmentMapper.update(null, new LambdaUpdateWrapper<AfterSaleReturnShipmentDO>()
                    .eq(AfterSaleReturnShipmentDO::getId, shipment.getId())
                    .eq(AfterSaleReturnShipmentDO::getProviderOrderNo, shipment.getProviderOrderNo())
                    .ne(AfterSaleReturnShipmentDO::getStatus, ReturnShipmentStatusEnum.CANCELLED.name())
                    .isNull(AfterSaleReturnShipmentDO::getWaybillNo)
                    .set(AfterSaleReturnShipmentDO::getWaybillNo, shipment.getWaybillNo()));
        }
        return shipmentMapper.selectById(shipment.getId());
    }

    private static ReceiverArea resolveArea(Integer areaId) {
        Area area = areaId == null ? null : AreaUtils.getArea(areaId);
        String province = null;
        String city = null;
        String district = null;
        while (area != null) {
            if (AreaTypeEnum.PROVINCE.getType().equals(area.getType())) province = area.getName();
            else if (AreaTypeEnum.CITY.getType().equals(area.getType())) city = area.getName();
            else if (AreaTypeEnum.DISTRICT.getType().equals(area.getType())) district = area.getName();
            area = area.getParent();
        }
        return new ReceiverArea(province, city, district);
    }

    private record ReceiverArea(String province, String city, String district) {
    }
}
