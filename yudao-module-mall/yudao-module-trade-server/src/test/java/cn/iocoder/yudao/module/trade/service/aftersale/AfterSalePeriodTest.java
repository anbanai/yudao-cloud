package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class AfterSalePeriodTest {

    @Test
    void normalAndReopenedDeadlinesAreExclusive() {
        var order = new TradeOrderDO().setStatus(30).setReceiveTime(LocalDateTime.parse("2026-12-01T10:00"));
        var normal = LocalDateTime.parse("2026-12-16T10:00");
        assertThat(AfterSalePeriod.deadline(order)).isEqualTo(normal);
        assertThat(AfterSalePeriod.isExpired(order, normal.minusNanos(1))).isFalse();
        assertThat(AfterSalePeriod.isExpired(order, normal)).isTrue();
        var extended = LocalDateTime.parse("2026-12-27T14:00");
        order.setAfterSaleReopenUntil(extended);
        assertThat(AfterSalePeriod.isExpired(order, extended.minusNanos(1))).isFalse();
        assertThat(AfterSalePeriod.isExpired(order, extended)).isTrue();
        order.setAfterSaleReopenUntil(normal.minusDays(1));
        assertThat(AfterSalePeriod.deadline(order)).isEqualTo(normal);
    }
}
