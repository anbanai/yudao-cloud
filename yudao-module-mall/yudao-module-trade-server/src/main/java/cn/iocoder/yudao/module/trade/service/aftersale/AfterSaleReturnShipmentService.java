package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleRespVO.ReturnRecipient;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppReturnShipmentCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleReturnRecipientReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;

import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleReturnShipmentManualReqVO;

import java.time.LocalDateTime;

import java.util.List;

public interface AfterSaleReturnShipmentService {

    ReturnRecipient getReturnRecipient(AfterSaleDO afterSale);

    ReturnRecipient updateReturnRecipient(Long userId, Long afterSaleId, AppAfterSaleReturnRecipientReqVO request);

    AfterSaleReturnShipmentDO preview(Long userId, Long afterSaleId);

    AfterSaleReturnShipmentDO create(Long userId, Long afterSaleId, AppReturnShipmentCreateReqVO request);

    AfterSaleReturnShipmentDO get(Long userId, Long afterSaleId);

    List<AfterSaleReturnShipmentDO> getCancelledShipments(Long userId, Long afterSaleId);

    AfterSaleReturnShipmentDO getAdminShipment(Long afterSaleId);

    List<AfterSaleReturnTraceDO> getTraces(Long userId, Long afterSaleId);

    /** Read cached buyer-visible traces without querying the carrier or changing lifecycle state. */
    List<AfterSaleReturnTraceDO> getBuyerShipmentTraces(Long userId, Long afterSaleId);

    /** 用户主动查看轨迹，查询失败时不能把空缓存当成无轨迹。 */
    List<AfterSaleReturnTraceDO> queryBuyerTraces(Long userId, Long afterSaleId);

    List<AfterSaleReturnTraceDO> getCancelledShipmentTraces(Long userId, Long afterSaleId, Long shipmentId);

    List<AfterSaleReturnTraceDO> getAdminTraces(Long afterSaleId);

    AdminTraceResult refreshAdminTraces(Long afterSaleId);

    record AdminTraceResult(List<AfterSaleReturnTraceDO> traces, String emptyReason) {
    }

    void cancel(Long userId, Long afterSaleId);

    void cancelAdmin(Long afterSaleId);

    AfterSaleReturnShipmentDO retry(Long afterSaleId);

    /** Query a provider order whose create response was unknown. */
    void recoverUnknown(Long returnShipmentId);

    void manualDelivery(Long operatorId, Long afterSaleId, AfterSaleReturnShipmentManualReqVO request);

    /** Apply buyer-deducted return freight exactly once before refund creation. */
    void applyRefundDeduction(AfterSaleDO afterSale);

    void syncStatus(Long returnShipmentId, String status, String eventId, String description,
                    String location);

    void syncStatus(Long returnShipmentId, String status, String eventId, String description,
                    String location, LocalDateTime occurredTime);

    boolean syncStatusByProviderRefs(String providerOrderNo, String waybillNo, String status, String eventId,
                                     String description, String location, Long tenantId);

    boolean syncStatusByProviderRefs(String providerOrderNo, String waybillNo, String status, String eventId,
                                     String description, String location, Long tenantId,
                                     LocalDateTime occurredTime);
}
