package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentReqVO.Create;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentReqVO.Update;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderReshipmentMapper;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

@Import(TradeOrderReshipmentService.class)
@EnableTransactionManagement
class TradeOrderReshipmentServiceTest extends BaseDbUnitTest {

    @Resource private TradeOrderReshipmentService service;
    @Resource private TradeOrderReshipmentMapper mapper;
    @Resource private TradeOrderMapper orders;
    @Resource private DataSource dataSource;
    @MockitoBean private DeliveryExpressService express;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(99L).setUserType(2), new MockHttpServletRequest());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO trade_order (id, no, type, terminal, user_id, user_ip, status, product_count, pay_status,
                    discount_price, delivery_price, adjust_price, pay_price, delivery_type, receiver_name,
                    receiver_mobile, receiver_area_id, receiver_detail_address, coupon_id, coupon_price, point_price)
                VALUES (1, 'T1', 0, 1, 7, '127.0.0.1', 10, 2, TRUE, 0, 0, 0, 100, 1, 'u', '1', 1, 'a', 0, 0, 0)
                """);
        jdbc.update("""
                INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count,
                    delivery_type, logistics_id, logistics_no)
                VALUES (11, 1, 'A', 7, 3, 20, 1, 1, 5, 'SF-0'), (12, 1, 'B', 7, 4, 10, 1, 1, NULL, NULL)
                """);
        when(express.validateDeliveryExpress(5L)).thenReturn(new DeliveryExpressDO().setId(5L).setName("顺丰").setCode("SF"));
        when(express.validateDeliveryExpress(6L)).thenReturn(new DeliveryExpressDO().setId(6L).setName("中通").setCode("ZTO"));
    }

    @AfterEach
    void clearUser() {
        SecurityContextHolder.clearContext();
    }

    private void add(Long parcel, String... numbers) {
        service.create(new Create(1L, parcel, List.of(numbers).stream()
                .map(no -> new TradeOrderReshipmentReqVO(5L, no)).toList()));
    }

    @Test
    void createUpdateAndRevokeKeepOriginalFulfillmentAndLogEachChange() {
        var before = jdbc.queryForMap("SELECT * FROM trade_order WHERE id = 1");
        var original = jdbc.queryForMap("SELECT * FROM trade_order_sub WHERE id = 11");
        add(11L, "SF-1", "SF-2", "SF-3");
        var rows = mapper.selectListByOrderId(1L);
        assertThat(rows).extracting(row -> row.getLogisticsNo()).containsExactly("SF-1", "SF-2", "SF-3");
        assertThat(rows).allMatch(row -> row.getSubOrderId() == 11L);
        Long id = rows.get(0).getId();
        service.update(new Update(1L, id, new TradeOrderReshipmentReqVO(6L, "Z-1")));
        assertThat(mapper.selectById(id).getLogisticsName()).isEqualTo("中通");
        service.delete(1L, id);
        assertThat(mapper.selectById(id)).isNull();
        assertThatThrownBy(() -> service.delete(1L, id)).isInstanceOf(ServiceException.class);
        add(11L, "Z-1");
        service.delete(1L, rows.get(1).getId());
        add(11L, "SF-2");
        assertThat(mapper.selectListByOrderId(1L)).hasSize(3);
        assertThat(jdbc.queryForMap("SELECT * FROM trade_order WHERE id = 1")).isEqualTo(before);
        assertThat(jdbc.queryForMap("SELECT * FROM trade_order_sub WHERE id = 11")).isEqualTo(original);
        assertThat(jdbc.queryForList("SELECT content FROM trade_order_log WHERE before_status = 10 AND after_status = 10",
                String.class)).hasSize(8).anyMatch(line -> line.contains("SF-1") && line.contains("Z-1"));
    }

    @Test
    void rejectsDuplicatesAcrossBatchOriginalAndOtherParcelsWithoutPartialWrites() {
        assertThatThrownBy(() -> add(11L, "A", "a")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> add(11L, "B", "SF-0")).isInstanceOf(ServiceException.class);
        assertThat(mapper.selectListByOrderId(1L)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trade_order_log", Integer.class)).isZero();
        jdbc.update("UPDATE trade_order_sub SET status = 20, logistics_id = 5, logistics_no = 'C' WHERE id = 12");
        add(11L, "A", "B");
        assertThatThrownBy(() -> add(12L, "A")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> add(11L, "C")).isInstanceOf(ServiceException.class);
        Long id = mapper.selectListByOrderId(1L).get(0).getId();
        assertThatThrownBy(() -> service.update(new Update(1L, id, new TradeOrderReshipmentReqVO(5L, "B"))))
                .isInstanceOf(ServiceException.class);
        assertThat(mapper.selectById(id).getLogisticsNo()).isEqualTo("A");
    }

    @Test
    void rollsBackTheFirstWaybillAndLogOnSecondInsertFailure() {
        // 承运商名称超出快照列宽，故障发生在第一条补寄和日志已经写入之后。
        when(express.validateDeliveryExpress(6L)).thenReturn(new DeliveryExpressDO().setId(6L).setName("A".repeat(129)));
        var request = new Create(1L, 11L, List.of(
                new TradeOrderReshipmentReqVO(5L, "SF-1"), new TradeOrderReshipmentReqVO(6L, "Z-1")));
        assertThatThrownBy(() -> service.create(request)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(mapper.selectListByOrderId(1L)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trade_order_log", Integer.class)).isZero();
    }

    @Test
    void rejectsWrongUnshippedCanceledPickupAndDeletedParcels() {
        for (Long id : new Long[]{null, 12L, 999L}) {
            assertThatThrownBy(() -> add(id, "A")).isInstanceOf(ServiceException.class);
        }
        jdbc.update("UPDATE trade_order SET status = 40");
        assertThatThrownBy(() -> add(11L, "A")).isInstanceOf(ServiceException.class);
        jdbc.update("UPDATE trade_order SET status = 30, delivery_type = 2");
        assertThatThrownBy(() -> add(11L, "A")).isInstanceOf(ServiceException.class);
        jdbc.update("UPDATE trade_order SET delivery_type = 1, deleted = TRUE");
        assertThatThrownBy(() -> add(11L, "A")).isInstanceOf(ServiceException.class);
        assertThat(mapper.selectListByOrderId(1L)).isEmpty();
    }

    @Test
    void completedLegacyOrderDoesNotDependOnAfterSaleDeadline() {
        jdbc.update("DELETE FROM trade_order_sub");
        jdbc.update("UPDATE trade_order SET status = 30, logistics_id = 5, logistics_no = 'OLD', receive_time = '2020-01-01'");
        assertThatThrownBy(() -> add(null, "OLD")).isInstanceOf(ServiceException.class);
        add(null, "NEW");
        assertThat(mapper.selectListByOrderId(1L)).singleElement().satisfies(row -> assertThat(row.getSubOrderId()).isNull());
    }

    @Test
    void tracksOnlyTheBuyersActiveReshipmentUnderItsOriginalParcel() {
        add(11L, "SF-1");
        Long id = mapper.selectListByOrderId(1L).get(0).getId();
        var query = new TradeOrderQueryServiceImpl();
        var sf = mock(LogisticsWaybillService.class);
        setField(query, "tradeOrderMapper", orders);
        setField(query, "reshipmentMapper", mapper);
        setField(query, "tradeLogisticsWaybillMapper", mock(TradeLogisticsWaybillMapper.class));
        setField(query, "deliveryExpressService", express);
        setField(query, "logisticsWaybillService", sf);
        when(express.getDeliveryExpress(5L)).thenReturn(new DeliveryExpressDO().setCode("SF"));
        assertThatThrownBy(() -> query.getReshipmentTrackList(1L, 8L, 11L, id)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> query.getReshipmentTrackList(1L, 7L, 12L, id)).isInstanceOf(ServiceException.class);
        var other = orders.selectById(1L).setId(2L).setNo("T2").setStatus(30).setLogisticsNo("OTHER").setLogisticsId(5L);
        orders.insert(other);
        assertThatThrownBy(() -> query.getReshipmentTrackList(2L, 7L, null, id)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.delete(2L, id)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.update(new Update(2L, id, new TradeOrderReshipmentReqVO(5L, "WRONG"))))
                .isInstanceOf(ServiceException.class);
        assertThat(query.getReshipments(1L)).singleElement().satisfies(row -> {
            assertThat(row.logisticsNo()).isEqualTo("SF-1");
            assertThat(row.subOrderId()).isEqualTo(11L);
        });
        assertThat(query.getReshipments(2L)).isEmpty();
        verifyNoInteractions(sf);
        query.getReshipmentTrackList(1L, 7L, 11L, id);
        verify(sf).queryTrace("SF-1");
        service.delete(1L, id);
        assertThatThrownBy(() -> query.getReshipmentTrackList(1L, 7L, 11L, id)).isInstanceOf(ServiceException.class);
        assertThat(query.getReshipments(1L)).isEmpty();
        verifyNoMoreInteractions(sf);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "单号", "AB.1", "12345678901234567890123456789012345678901234567890123456789012345"})
    void validatesEveryRowAndEdits(String number) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var item = new TradeOrderReshipmentReqVO(5L, number);
            assertThat(factory.getValidator().validate(new Create(1L, 11L,
                    List.of(new TradeOrderReshipmentReqVO(5L, "OK"), item)))).isNotEmpty();
            assertThat(factory.getValidator().validate(new Update(1L, 5L, item))).isNotEmpty();
        }
    }
}
