package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceOptionRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintTaskRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsTraceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface LogisticsWaybillService {
    List<LogisticsPrintDeviceOptionRespVO> getPrintDeviceOptions();
    LogisticsWaybillRespVO createWaybill(LogisticsWaybillCreateReqVO request);
    Long getCurrentDefaultDeviceId(TradeOrderSubDO subOrder);
    void reconcileWaybill(Long id);
    LogisticsWaybillRespVO getWaybill(Long id);
    List<LogisticsWaybillRespVO> getWaybills(Long orderId);
    Set<Long> getOrderIdsWithSfWaybills(Collection<Long> orderIds);
    List<LogisticsPrintTaskRespVO> getPrintTasks();
    LogisticsWaybillRespVO reprint(Long id, Long deviceId);
    void cancelWaybill(Long id);
    List<LogisticsTraceRespVO> syncTrace(Long id);
    List<LogisticsTraceRespVO> queryTrace(String waybillNo);
    List<LogisticsTraceRespVO> getTrace(Long id);
    void validateManualDelivery(Long orderId, Long subOrderId, Long logisticsId, String logisticsNo);
    default void validateManualDelivery(Long orderId, Long logisticsId, String logisticsNo) {
        validateManualDelivery(orderId, null, logisticsId, logisticsNo);
    }
    void deliverManually(TradeOrderDeliveryReqVO request);
}
