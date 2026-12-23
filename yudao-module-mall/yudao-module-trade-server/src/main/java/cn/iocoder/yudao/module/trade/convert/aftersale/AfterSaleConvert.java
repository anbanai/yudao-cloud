package cn.iocoder.yudao.module.trade.convert.aftersale;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.product.api.property.dto.ProductPropertyValueDetailRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleDetailRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleRespPageItemVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.log.AfterSaleLogRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.base.member.user.MemberUserRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.base.product.property.ProductPropertyValueDetailRespVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Mappings;
import org.mapstruct.Named;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO.TRACK_RETURN_TO_SENDER;
import static cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO.TRACK_SIGNED;

@Mapper
public interface AfterSaleConvert {

    AfterSaleConvert INSTANCE = Mappers.getMapper(AfterSaleConvert.class);

    @Mappings({
            @Mapping(target = "id", ignore = true),
            @Mapping(target = "createTime", ignore = true),
            @Mapping(target = "updateTime", ignore = true),
            @Mapping(target = "creator", ignore = true),
            @Mapping(target = "updater", ignore = true),
    })
    AfterSaleDO convert(AppAfterSaleCreateReqVO createReqVO, TradeOrderItemDO tradeOrderItem);

    @Mappings({
            @Mapping(source = "afterSale.orderId", target = "merchantOrderId"),
            @Mapping(source = "afterSale.id", target = "merchantRefundId"),
            @Mapping(source = "afterSale.applyReason", target = "reason"),
            @Mapping(source = "afterSale.refundPrice", target = "price"),
            @Mapping(source = "orderProperties.payAppKey", target = "appKey"),
    })
    PayRefundCreateReqDTO convert(String userIp, AfterSaleDO afterSale, TradeOrderProperties orderProperties);

    MemberUserRespVO convert(MemberUserRespDTO bean);

    PageResult<AfterSaleRespPageItemVO> convertPage(PageResult<AfterSaleDO> page);

    default PageResult<AfterSaleRespPageItemVO> convertPage(PageResult<AfterSaleDO> pageResult,
                                                            Map<Long, MemberUserRespDTO> memberUsers) {
        PageResult<AfterSaleRespPageItemVO> voPageResult = convertPage(pageResult);
        // 处理会员
        voPageResult.getList().forEach(afterSale -> afterSale.setUser(
                convert(memberUsers.get(afterSale.getUserId()))));
        return voPageResult;
    }

    ProductPropertyValueDetailRespVO convert(ProductPropertyValueDetailRespDTO bean);

    default AfterSaleDetailRespVO convert(AfterSaleDO afterSale, TradeOrderDO order, TradeOrderItemDO orderItem,
                                          List<AfterSaleLogDO> logs) {
        AfterSaleDetailRespVO respVO = convert02(afterSale);
        // 处理订单信息
        respVO.setOrder(convert(order));
        respVO.setOrderItem(convert02(orderItem));
        // 处理售后日志
        respVO.setLogs(convertList1(logs));
        return respVO;
    }

    List<AfterSaleLogRespVO> convertList1(List<AfterSaleLogDO> list);
    AfterSaleDetailRespVO convert02(AfterSaleDO bean);
    AfterSaleDetailRespVO.OrderItem convert02(TradeOrderItemDO bean);

    @Mapping(target = "payChannelName", source = "payChannelCode", qualifiedByName = "payChannelName")
    @Mapping(target = "receiverName", ignore = true)
    @Mapping(target = "receiverMobile", ignore = true)
    @Mapping(target = "receiverAreaName", ignore = true)
    @Mapping(target = "receiverDetailAddress", ignore = true)
    @Mapping(target = "shipment", ignore = true)
    AfterSaleDetailRespVO.OriginalOrder convert(TradeOrderDO bean);

    @Named("payChannelName")
    static String payChannelName(String code) {
        PayChannelEnum channel = PayChannelEnum.getByCode(code);
        return channel == null ? null : channel.getName();
    }

    /** 轨迹原文可能包含姓名、联系方式及详细地址，只输出固定文案。 */
    static String describeTrack(ExpressTrackRespDTO track) {
        // 忽略快递短信末尾的签收提示、免责声明等内容。
        String event = StrUtil.blankToDefault(track.getContent(), "").split("[。；;！!\\n]|[，,]\\s*(?=请|若|如|是否)", 2)[0];
        if (StrUtil.startWithAny(event, "请", "如已", "若", "是否")) {
            return "物流有更新";
        }
        if (!StrUtil.containsAny(event, "未拒收", "未退回", "取消退回", "取消退件")
                && StrUtil.containsAny(event, "拒收", "退回", "退件")) {
            return TRACK_RETURN_TO_SENDER;
        }
        if (StrUtil.containsAny(event, "拦截", "派送异常", "派送失败", "签收失败", "无法派送")) {
            return "物流异常";
        }
        if (StrUtil.containsAny(event, "正在派送", "正在派件", "派送中", "派件中")) {
            return "派送中";
        }
        if (!StrUtil.containsAny(event, "未签收", "请", "若", "如已", "如果", "是否", "尚未", "未能", "取消签收")
                && StrUtil.containsAny(event, "已签收", "已被签收", "签收成功", "已由本人签收")) {
            return TRACK_SIGNED;
        }
        if (StrUtil.containsAny(event, "已到达", "已离开", "已发出", "已发往", "运输中", "转运中")) {
            return "运输中";
        }
        if (StrUtil.containsAny(event, "已揽收", "已揽件", "已收取快件", "已收件")) {
            return "已揽收";
        }
        return "物流有更新";
    }

}
