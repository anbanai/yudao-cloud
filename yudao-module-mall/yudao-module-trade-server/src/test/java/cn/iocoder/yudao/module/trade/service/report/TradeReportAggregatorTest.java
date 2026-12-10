package cn.iocoder.yudao.module.trade.service.report;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TradeReportAggregatorTest {

    private final TradeReportAggregator aggregator = new TradeReportAggregator();

    @Test
    void picking_usesSplitShipmentStatusAndSkipsRefundsIncludingLegacyOrders() {
        var order = new TradeOrderDO().setStatus(10);
        var item = new TradeOrderItemDO().setSubOrderId(2L);
        var sub = new TradeOrderSubDO().setStatus(20);
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, sub, List.of(10), Set.of())).isFalse();
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, sub, List.of(20), Set.of())).isTrue();
        sub.setStatus(10);
        for (int claim : List.of(10, 20)) {
            assertThat(TradeReportServiceImpl.isPickingItem(order, item.setAfterSaleStatus(claim), sub, List.of(10), Set.of())).isFalse();
        }
        item.setAfterSaleStatus(0);
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, sub, List.of(10), Set.of())).isTrue();
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, null, List.of(10), Set.of())).isFalse();
        order.setId(1L).setRefundStatus(10);
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, sub, List.of(10), Set.of())).isFalse();
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, sub, List.of(10), Set.of(1L))).isTrue();
        order.setRefundStatus(0);
        item.setSubOrderId(null);
        assertThat(TradeReportServiceImpl.isPickingItem(order, item, null, List.of(10), Set.of())).isTrue();
        assertThat(TradeReportServiceImpl.isPickingItem(order.setRefundStatus(20), item, null, List.of(10), Set.of())).isFalse();
    }

    @Test
    void sortsEqualQuantitiesByProductAndSkuRegardlessOfInputOrder() {
        var first = new TradeReportAggregator.Line(1L, 1L, 2L, "A", null, null, "白茶", 1, 200);
        var second = new TradeReportAggregator.Line(2L, 1L, 3L, "A", null, null, "红茶", 1, 300);
        var third = new TradeReportAggregator.Line(3L, 2L, 1L, "B", null, null, null, 1, 100);
        assertThat(aggregator.aggregate(List.of(third, second, first)))
                .extracting(TradeReportAggregator.Row::skuId).containsExactly(2L, 3L, 1L);
    }

    @Test
    void aggregate_emptyInput_returnsEmptyRows() {
        assertThat(aggregator.aggregate(List.of())).isEmpty();
    }

    @Test
    void aggregate_mergesSameSkuAndPropertiesAndKeepsDifferentPropertiesSeparate() {
        List<TradeReportAggregator.Line> lines = List.of(
                new TradeReportAggregator.Line(10L, 100L, "Tea", "https://img/tea.png", "SKU-10", "Green", 2, 1200),
                new TradeReportAggregator.Line(11L, 100L, "Tea", "https://img/tea.png", "SKU-10", "Green", 3, 1800),
                new TradeReportAggregator.Line(12L, 100L, "Tea", "https://img/tea.png", "SKU-10", "Black", 1, 700)
        );

        List<TradeReportAggregator.Row> rows = aggregator.aggregate(lines);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).quantity()).isEqualTo(5);
        assertThat(rows.get(0).amount()).isEqualTo(3000);
        assertThat(rows.get(0).orderCount()).isEqualTo(2);
        assertThat(rows.get(1).properties()).isEqualTo("Black");
    }

    @Test
    void aggregate_keepsSameSkuFromDifferentSpuSeparate() {
        List<TradeReportAggregator.Line> lines = List.of(
                new TradeReportAggregator.Line(10L, 1L, 100L, "Tea A", null, "SKU-10", "Green", 1, 500),
                new TradeReportAggregator.Line(11L, 2L, 100L, "Tea B", null, "SKU-10", "Green", 2, 1000)
        );

        List<TradeReportAggregator.Row> rows = aggregator.aggregate(lines);

        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(TradeReportAggregator.Row::spuId)
                .containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void aggregate_ignoresNullLines_andCountsDistinctOrders() {
        List<TradeReportAggregator.Line> lines = Arrays.asList(
                null,
                new TradeReportAggregator.Line(10L, 100L, "Tea", null, "SKU-10", "Green", 1, 500),
                new TradeReportAggregator.Line(10L, 100L, "Tea", null, "SKU-10", "Green", 2, 1000)
        );

        List<TradeReportAggregator.Row> rows = aggregator.aggregate(lines);

        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.quantity()).isEqualTo(3);
            assertThat(row.amount()).isEqualTo(1500);
            assertThat(row.orderCount()).isEqualTo(1);
            assertThat(row.orderIds()).containsExactly(10L);
        });
    }

}
