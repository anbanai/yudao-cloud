package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TradeOrderFilterTest extends BaseDbUnitTest {

    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private TradeOrderSubMapper subOrderMapper;
    @Resource
    private DataSource dataSource;

    @Test
    void afterSaleShipmentRequiresMatchingParentAndReadsOnlyLogisticsEvenAfterDeletion() {
        JdbcTemplate jdbc = seedFulfillmentOrder();
        jdbc.update("""
                UPDATE trade_order_sub SET status = 20, logistics_id = 7, logistics_no = 'SF123456',
                    delivery_time = '2026-12-16 09:00:00', sender_phone = '13800000000', deleted = TRUE WHERE id = 2
                """);
        assertThat(subOrderMapper.selectShipmentIncludingDeleted(99L, 2L)).isNull();
        TradeOrderSubDO parcel = subOrderMapper.selectShipmentIncludingDeleted(1L, 2L);
        assertThat(parcel.getStatus()).isEqualTo(20);
        assertThat(parcel.getLogisticsId()).isEqualTo(7L);
        assertThat(parcel.getLogisticsNo()).isEqualTo("SF123456");
        assertThat(parcel.getDeliveryTime()).isEqualTo("2026-12-16T09:00:00");
        assertThat(parcel.getSenderPhone()).isNull();
    }

    @Test
    void fulfillmentFiltersRequireOneMatchingLiveSubOrderForPageAndSummary() {
        JdbcTemplate jdbc = seedFulfillmentOrder();
        assertFulfillmentMatches(new TradeOrderPageReqVO(), true);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setMerchantId(3L), true);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setShippingCardId(12L), true);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setMerchantId(3L).setShippingCardId(12L), true);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setMerchantId(3L).setShippingCardId(13L), false);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setShippingCardId(99L), false);
        jdbc.update("UPDATE trade_order_sub SET deleted = TRUE WHERE id = 2");
        assertFulfillmentMatches(new TradeOrderPageReqVO().setMerchantId(3L), false);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setShippingCardId(12L), false);
        assertFulfillmentMatches(new TradeOrderPageReqVO(), true);
    }

    @Test
    void pendingFilterRequiresAnEligibleItemOnTheMatchingSubOrder() {
        JdbcTemplate jdbc = seedFulfillmentOrder();
        var query = new TradeOrderPageReqVO().setStatus(10).setMerchantId(3L).setShippingCardId(12L);
        assertFulfillmentMatches(query, true);
        jdbc.update("UPDATE trade_order_sub SET status = 20 WHERE id = 2");
        assertFulfillmentMatches(query, false);
        jdbc.update("UPDATE trade_order_sub SET status = 10 WHERE id = 2");
        jdbc.update("UPDATE trade_order_item SET after_sale_status = 20 WHERE sub_order_id = 2");
        assertFulfillmentMatches(query, false);
        assertFulfillmentMatches(new TradeOrderPageReqVO().setStatus(10).setMerchantId(4L), true);
        jdbc.update("UPDATE trade_order_item SET after_sale_status = 0, deleted = TRUE WHERE sub_order_id = 2");
        assertFulfillmentMatches(query, false);
    }

    @Test
    void filterOptionsReadHistoricalSnapshotsAndExcludeDeletedRows() {
        JdbcTemplate jdbc = seedFulfillmentOrder();
        jdbc.update("UPDATE trade_order_sub SET shipping_card_name = '历史卡' WHERE id = 2");
        jdbc.update("UPDATE trade_order_sub SET deleted = TRUE WHERE id = 3");
        assertThat(subOrderMapper.selectFilterOptions()).singleElement().satisfies(option -> {
            assertThat(option.getMerchantId()).isEqualTo(3L);
            assertThat(option.getShippingCardId()).isEqualTo(12L);
            assertThat(option.getShippingCardName()).isEqualTo("历史卡");
            assertThat(option.getSenderPhone()).isNull();
        });
    }

    private JdbcTemplate seedFulfillmentOrder() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO trade_order (id, no, type, terminal, user_id, user_ip, status, product_count, pay_status,
                    discount_price, delivery_price, adjust_price, pay_price, delivery_type, receiver_name,
                    receiver_mobile, receiver_area_id, receiver_detail_address, coupon_id, coupon_price, point_price, refund_status)
                VALUES (1, 'T1', 0, 1, 1, '127.0.0.1', 10, 2, TRUE, 0, 0, 0, 200, 1, 'u', '13800000000', 1, 'a', 0, 0, 0, 0)
                """);
        jdbc.update("""
                INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, merchant_name, shipping_card_id, status, product_count)
                VALUES (2, 1, 'SUB2', 1, 3, '商家甲', 12, 10, 1),
                       (3, 1, 'SUB3', 1, 4, '商家乙', 13, 10, 1)
                """);
        jdbc.update("""
                INSERT INTO trade_order_item (id, user_id, order_id, sub_order_id, spu_id, spu_name, sku_id, count,
                    comment_status, price, discount_price, pay_price, after_sale_status)
                VALUES (11, 1, 1, 2, 1, '甲商品', 1, 1, FALSE, 100, 0, 100, 0),
                       (12, 1, 1, 3, 1, '乙商品', 1, 1, FALSE, 100, 0, 100, 0)
                """);
        return jdbc;
    }

    private void assertFulfillmentMatches(TradeOrderPageReqVO query, boolean matches) {
        assertThat(orderMapper.selectPage(query, Set.of()).getTotal()).isEqualTo(matches ? 1L : 0L);
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).hasSize(matches ? 1 : 0);
    }

    @Test
    void pendingCommentPageAndCountRequireAnEligibleOrderItem() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO trade_order (id, no, type, terminal, user_id, user_ip, status, product_count, pay_status,
                    discount_price, delivery_price, adjust_price, pay_price, delivery_type, receiver_name,
                    receiver_mobile, receiver_area_id, receiver_detail_address, coupon_id, coupon_price, point_price,
                    refund_status, comment_status)
                VALUES (1, 'T1', 0, 1, 1, '127.0.0.1', 30, 2, TRUE, 0, 0, 0, 200, 1, 'u', '13800000000', 1, 'a', 0, 0, 0, 0, FALSE),
                       (2, 'T2', 0, 1, 1, '127.0.0.1', 30, 2, TRUE, 0, 0, 0, 200, 1, 'u', '13800000000', 1, 'a', 0, 0, 0, 0, FALSE)
                """);
        jdbc.update("""
                INSERT INTO trade_order_item (id, user_id, order_id, spu_id, spu_name, sku_id, count,
                    comment_status, price, discount_price, pay_price, after_sale_status)
                VALUES (11, 1, 1, 1, 'eligible', 1, 1, FALSE, 100, 0, 100, 0),
                       (12, 1, 1, 1, 'refunded', 1, 1, FALSE, 100, 0, 100, 20),
                       (21, 1, 2, 1, 'applying', 1, 1, FALSE, 100, 0, 100, 10),
                       (22, 1, 2, 1, 'reviewed', 1, 1, TRUE, 100, 0, 100, 0)
                """);
        var query = new AppTradeOrderPageReqVO().setStatus(30).setCommentStatus(false);

        assertThat(orderMapper.selectPage(query, 1L).getList()).extracting(TradeOrderDO::getId).containsExactly(1L);
        assertThat(orderMapper.selectCountByUserIdAndStatus(1L, 30, false)).isEqualTo(1L);
        assertThat(orderMapper.selectCountByUserIdAndStatus(1L, null, null)).isEqualTo(2L);
    }

    @Test
    void pageAndSummaryMatchTheSameFulfillmentAndReceiver() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO trade_order (id, no, type, terminal, user_id, user_ip, status, product_count, pay_status,
                    discount_price, delivery_price, adjust_price, pay_price, delivery_type, receiver_name,
                    receiver_mobile, receiver_area_id, receiver_detail_address, coupon_id, coupon_price, point_price, refund_status)
                VALUES (1, 'T1', 0, 1, 1, '127.0.0.1', 20, 1, TRUE, 0, 0, 0, 100, 1, 'u', '13800000000', 1, 'a', 0, 0, 0, 0)
                """);
        jdbc.update("""
                INSERT INTO trade_order_sub (id,order_id,no,user_id,merchant_id,merchant_name,status,product_count)
                VALUES (2,1,'SUB1',1,3,'茶行',20,1)
                """);
        var query = new TradeOrderPageReqVO().setSubNo("SUB1").setMerchantName("茶").setMerchantId(3L)
                .setShippingCardId(12L).setReceiverMobile("13800000000");
        jdbc.update("UPDATE trade_order_sub SET shipping_card_id = 12 WHERE id = 2");
        assertThat(orderMapper.selectPage(query, Set.of()).getList()).extracting(TradeOrderDO::getId).containsExactly(1L);
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).hasSize(1);
        query.setMerchantId(4L);
        assertThat(orderMapper.selectPage(query, Set.of()).getTotal()).isZero();
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).isEmpty();
        query.setMerchantId(3L).setReceiverMobile("13900000000");
        assertThat(orderMapper.selectPage(query, Set.of()).getTotal()).isZero();
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).isEmpty();
    }

    @Test
    void listSubOrdersBySeveralOrderIdsReturnsOnlyMatchingOrders() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, merchant_name, buyer_remark, status, product_count)
                VALUES (21, 1, 'SUB21', 1, 3, '茶行甲', '先送甲', 20, 1),
                       (22, 2, 'SUB22', 1, 4, '茶行乙', '先送乙', 20, 1),
                       (23, 1, 'SUB23', 1, 5, '茶行丙', '后送丙', 20, 1),
                       (24, 3, 'SUB24', 1, 6, '茶行丁', '其他订单', 20, 1)
                """);

        List<TradeOrderSubDO> subOrders = subOrderMapper.selectListByOrderIds(List.of(1L, 2L));
        assertThat(subOrders).extracting(TradeOrderSubDO::getId).containsExactly(21L, 22L, 23L);
        assertThat(subOrders).extracting(TradeOrderSubDO::getBuyerRemark).containsExactly("先送甲", "先送乙", "后送丙");
        assertThat(subOrderMapper.selectListByOrderIds(List.of())).isEmpty();
    }
}
