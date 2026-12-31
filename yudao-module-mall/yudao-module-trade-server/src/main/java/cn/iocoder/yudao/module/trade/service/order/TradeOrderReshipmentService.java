package cn.iocoder.yudao.module.trade.service.order;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderReshipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderReshipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderOperateTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static cn.iocoder.yudao.module.trade.enums.order.TradeOrderOperateTypeEnum.*;

/** 线下协商的补寄仅登记运单，不执行订单发货。 */
@Service
public class TradeOrderReshipmentService {

    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private TradeOrderSubMapper subOrderMapper;
    @Resource
    private TradeOrderReshipmentMapper reshipmentMapper;
    @Resource
    private TradeOrderLogMapper logMapper;
    @Resource
    private DeliveryExpressService expressService;

    @Transactional(rollbackFor = Exception.class)
    public void create(TradeOrderReshipmentReqVO.Create request) {
        TradeOrderDO order = lockOrder(request.orderId());
        List<TradeOrderSubDO> parcels = subOrderMapper.selectListByOrderIdForUpdate(order.getId());
        String parcel = validateParcel(order, parcels, request.subOrderId());
        Set<String> used = usedWaybills(order, parcels, null);
        var rows = request.items().stream().map(item -> buildRow(item, used)
                .setOrderId(order.getId()).setSubOrderId(request.subOrderId())).toList();
        for (TradeOrderReshipmentDO row : rows) {
            reshipmentMapper.insert(row);
            log(order, parcel, ADMIN_RESHIPMENT_CREATE, row, "");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(TradeOrderReshipmentReqVO.Update request) {
        TradeOrderDO order = lockOrder(request.orderId());
        TradeOrderReshipmentDO existing = getExisting(order.getId(), request.id());
        List<TradeOrderSubDO> parcels = subOrderMapper.selectListByOrderIdForUpdate(order.getId());
        String parcel = validateParcel(order, parcels, existing.getSubOrderId());
        TradeOrderReshipmentDO row = buildRow(request.item(), usedWaybills(order, parcels, existing.getId()));
        reshipmentMapper.updateById(row.setId(existing.getId()));
        log(order, parcel, ADMIN_RESHIPMENT_UPDATE, row, describe(existing));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long orderId, Long id) {
        TradeOrderDO order = lockOrder(orderId);
        TradeOrderReshipmentDO existing = getExisting(orderId, id);
        String parcel = validateParcel(order, subOrderMapper.selectListByOrderIdForUpdate(orderId), existing.getSubOrderId());
        reshipmentMapper.deleteById(id);
        log(order, parcel, ADMIN_RESHIPMENT_DELETE, existing, "");
    }

    private TradeOrderDO lockOrder(Long id) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        return order;
    }

    private TradeOrderReshipmentDO getExisting(Long orderId, Long id) {
        TradeOrderReshipmentDO row = reshipmentMapper.selectByOrderIdAndId(orderId, id);
        if (row == null) {
            throw exception(ORDER_RESHIPMENT_NOT_FOUND);
        }
        return row;
    }

    public static boolean canReship(TradeOrderDO order, TradeOrderSubDO parcel) {
        if (Boolean.TRUE.equals(order.getDeleted()) || !TradeOrderStatusEnum.havePaid(order.getStatus())
                || !DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType())) {
            return false;
        }
        if (parcel == null) {
            return TradeOrderStatusEnum.haveDelivered(order.getStatus()) && StrUtil.isNotBlank(order.getLogisticsNo());
        }
        return !Boolean.TRUE.equals(parcel.getDeleted()) && TradeOrderStatusEnum.haveDelivered(parcel.getStatus())
                && DeliveryTypeEnum.EXPRESS.getType().equals(parcel.getDeliveryType()) && StrUtil.isNotBlank(parcel.getLogisticsNo());
    }

    private String validateParcel(TradeOrderDO order, List<TradeOrderSubDO> parcels, Long subOrderId) {
        if (parcels.isEmpty() && subOrderId == null && canReship(order, null)) {
            return "原订单 " + order.getNo();
        }
        return parcels.stream().filter(p -> p.getId().equals(subOrderId) && canReship(order, p))
                .map(p -> "履约单 " + p.getNo()).findFirst().orElseThrow(() -> exception(ORDER_RESHIPMENT_DENIED));
    }

    private Set<String> usedWaybills(TradeOrderDO order, List<TradeOrderSubDO> parcels, Long excludeId) {
        Set<String> used = new HashSet<>();
        used.add(key(order.getLogisticsId(), order.getLogisticsNo()));
        parcels.forEach(p -> used.add(key(p.getLogisticsId(), p.getLogisticsNo())));
        reshipmentMapper.selectListByOrderId(order.getId()).stream()
                .filter(row -> !Objects.equals(row.getId(), excludeId))
                .forEach(row -> used.add(key(row.getLogisticsId(), row.getLogisticsNo())));
        return used;
    }

    private static String key(Long carrier, String number) {
        return carrier + ":" + StrUtil.blankToDefault(number, "").toUpperCase(Locale.ROOT);
    }

    private TradeOrderReshipmentDO buildRow(TradeOrderReshipmentReqVO item, Set<String> used) {
        if (!used.add(key(item.logisticsId(), item.logisticsNo()))) {
            throw exception(ORDER_RESHIPMENT_DUPLICATE, item.logisticsNo());
        }
        var express = expressService.validateDeliveryExpress(item.logisticsId());
        return new TradeOrderReshipmentDO().setLogisticsId(express.getId()).setLogisticsName(express.getName())
                .setLogisticsNo(item.logisticsNo());
    }

    private static String describe(TradeOrderReshipmentDO row) {
        return row.getLogisticsName() + " " + row.getLogisticsNo();
    }

    private void log(TradeOrderDO order, String parcel, TradeOrderOperateTypeEnum type,
                     TradeOrderReshipmentDO row, String before) {
        // 与补寄明细在同一事务写入，避免异步日志先于批次提交。
        String content = StrUtil.format(type.getContent(), Map.of("parcel", parcel, "shipment", describe(row), "before", before));
        logMapper.insert(new TradeOrderLogDO().setOrderId(order.getId()).setOperateType(type.getType())
                .setUserId(getLoginUserId()).setUserType(UserTypeEnum.ADMIN.getValue()).setContent(content)
                .setBeforeStatus(order.getStatus()).setAfterStatus(order.getStatus()));
    }
}
