package cn.iocoder.yudao.module.trade.convert.order;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageItemRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TradeOrderConvertTest {

    @Test
    void testConvertPage02_onlyUnpaidOrderIncludesConfiguredDeadline() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 11, 8, 15);
        TradeOrderDO unpaid = new TradeOrderDO().setId(1L).setStatus(TradeOrderStatusEnum.UNPAID.getStatus())
                .setUserRemark("请工作日送达");
        unpaid.setCreateTime(created);
        TradeOrderDO paid = new TradeOrderDO().setId(2L).setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus());
        paid.setCreateTime(created);
        TradeOrderProperties properties = new TradeOrderProperties();
        properties.setPayExpireTime(Duration.ofMinutes(17));

        PageResult<AppTradeOrderPageItemRespVO> page = TradeOrderConvert.INSTANCE.convertPage02(
                new PageResult<>(List.of(unpaid, paid), 2L), List.of(), properties);

        assertThat(page.getList()).extracting(AppTradeOrderPageItemRespVO::getPayExpireTime)
                .containsExactly(created.plusMinutes(17), null);
        assertThat(page.getList()).extracting(AppTradeOrderPageItemRespVO::getUserRemark)
                .containsExactly("请工作日送达", null);
    }
}
