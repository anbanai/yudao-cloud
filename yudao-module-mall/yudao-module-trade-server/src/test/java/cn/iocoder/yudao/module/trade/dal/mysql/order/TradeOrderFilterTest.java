package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TradeOrderFilterTest extends BaseDbUnitTest {

    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private DataSource dataSource;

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
        var query = new TradeOrderPageReqVO().setSubNo("SUB1").setMerchantName("茶").setReceiverMobile("13800000000");
        assertThat(orderMapper.selectPage(query, Set.of()).getList()).extracting(TradeOrderDO::getId).containsExactly(1L);
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).hasSize(1);
        query.setReceiverMobile("13900000000");
        assertThat(orderMapper.selectPage(query, Set.of()).getTotal()).isZero();
        assertThat(orderMapper.selectOrderSummaryGroupByRefundStatus(query, Set.of())).isEmpty();
    }
}
