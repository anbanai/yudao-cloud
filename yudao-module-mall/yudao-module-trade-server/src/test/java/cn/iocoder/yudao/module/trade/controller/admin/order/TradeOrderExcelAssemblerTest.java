package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderExcelVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.framework.excel.core.convert.MoneyConvert;
import cn.idev.excel.annotation.ExcelProperty;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TradeOrderExcelAssemblerTest {

    @Test
    void assembleCreatesOneRowPerSkuAndRepeatsOrderFields() {
        TradeOrderDO order = new TradeOrderDO();
        order.setId(1L);
        order.setNo("order-1");
        order.setType(0);
        order.setStatus(10);
        order.setTerminal(10);
        order.setUserId(12L);
        order.setReceiverAreaId(310101);
        order.setReceiverDetailAddress("路 1 号");
        order.setCouponPrice(100);
        order.setPointPrice(200);
        order.setVipPrice(300);

        TradeOrderItemDO firstItem = new TradeOrderItemDO();
        firstItem.setOrderId(1L);
        firstItem.setSubOrderId(11L);
        firstItem.setSpuName("茶叶");
        firstItem.setSkuId(101L);
        firstItem.setCount(2);
        firstItem.setPrice(1200);
        firstItem.setProperties(List.of(property("规格", "100g"), property("包装", "罐装")));
        firstItem.setCouponPrice(100);
        firstItem.setPointPrice(200);
        firstItem.setVipPrice(300);

        TradeOrderItemDO secondItem = new TradeOrderItemDO();
        secondItem.setOrderId(1L);
        secondItem.setSubOrderId(12L);
        secondItem.setSpuName("茶叶");
        secondItem.setSkuId(102L);
        secondItem.setCount(1);
        secondItem.setPrice(2500);
        secondItem.setProperties(List.of(property("规格", "250g")));
        secondItem.setDiscountPrice(400);

        TradeOrderSubDO firstSub = new TradeOrderSubDO();
        firstSub.setId(11L);
        firstSub.setMerchantName("甲商家");
        firstSub.setNo("sub-1");
        firstSub.setShippingCardName("上海发货档案");
        firstSub.setMerchantRemark("分开发货");
        TradeOrderSubDO secondSub = new TradeOrderSubDO();
        secondSub.setId(12L);
        secondSub.setMerchantName("乙商家");
        secondSub.setNo("sub-2");
        secondSub.setShippingCardName("杭州发货档案");

        List<TradeOrderExcelVO> rows = TradeOrderExcelAssembler.assemble(
                List.of(order), List.of(firstItem, secondItem), List.of(firstSub, secondSub));

        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(TradeOrderExcelVO::getNo).containsExactly("order-1", "order-1");
        assertThat(rows).extracting(TradeOrderExcelVO::getSkuId).containsExactly(101L, 102L);
        assertThat(rows).extracting(TradeOrderExcelVO::getProductProperties)
                .containsExactly("规格:100g；包装:罐装", "规格:250g");
        assertThat(rows).extracting(TradeOrderExcelVO::getProductCount).containsExactly(2, 1);
        assertThat(rows).extracting(TradeOrderExcelVO::getProductPrice).containsExactly(1200, 2500);
        assertThat(rows).extracting(TradeOrderExcelVO::getMerchantName,
                TradeOrderExcelVO::getSubOrderNo, TradeOrderExcelVO::getShippingCardName,
                TradeOrderExcelVO::getMerchantRemark)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("甲商家", "sub-1", "上海发货档案", "分开发货"),
                        org.assertj.core.groups.Tuple.tuple("乙商家", "sub-2", "杭州发货档案", null));
        assertThat(rows).extracting(TradeOrderExcelVO::getStatus)
                .containsExactly("待发货", "待发货");
        assertThat(rows).extracting(TradeOrderExcelVO::getType)
                .containsExactly("普通订单", "普通订单");
        assertThat(rows).extracting(TradeOrderExcelVO::getTerminal)
                .containsExactly("微信小程序", "微信小程序");
        assertThat(rows).extracting(TradeOrderExcelVO::getStoreDiscountMethod)
                .containsExactly("优惠券、积分抵扣、会员折扣", "活动优惠");
        assertThat(rows).extracting(TradeOrderExcelVO::getReceiverAddress)
                .containsExactly("上海市 上海市 黄浦区 路 1 号", "上海市 上海市 黄浦区 路 1 号");
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getMemberMobile()).isNull();
            assertThat(row.getMemberLevel()).isNull();
            assertThat(row.getUserNickname()).isNull();
            assertThat(row.getProductCategory()).isNull();
            assertThat(row.getProductGroup()).isNull();
        });
    }

    @Test
    void assembleKeepsOrdersWithoutItems() {
        TradeOrderDO order = new TradeOrderDO();
        order.setNo("empty-order");

        List<TradeOrderExcelVO> rows = TradeOrderExcelAssembler.assemble(List.of(order), List.of(), List.of());

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getNo()).isEqualTo("empty-order");
        assertThat(rows.get(0).getSpuName()).isNull();
        assertThat(rows.get(0).getSkuId()).isNull();
        assertThat(rows.get(0).getProductProperties()).isNull();
        assertThat(rows.get(0).getProductCount()).isNull();
    }

    @Test
    void excelColumnsKeepRequestedOrderAndMoneyColumnsUseYuanConverter() throws Exception {
        List<String> columns = java.util.Arrays.stream(TradeOrderExcelVO.class.getDeclaredFields())
                .map(field -> field.getAnnotation(ExcelProperty.class))
                .filter(java.util.Objects::nonNull)
                .map(property -> (String) property.value()[0])
                .toList();

        assertThat(columns).containsExactly(
                "订单号", "订单状态", "订单类型", "订单来源", "履约商家", "履约单号", "发货档案",
                "订单创建时间", "店铺优惠方式", "收货人手机号", "收货人姓名", "收货地址", "买家备注",
                "会员手机号", "买家会员等级", "用户昵称", "用户 UID", "商家订单备注", "商品名称",
                "SKU 编号", "商品规格", "购买数量", "商品单价", "商品分类", "商品分组");
        assertMoneyConverter("productPrice");
    }

    private static void assertMoneyConverter(String fieldName) throws Exception {
        Field field = TradeOrderExcelVO.class.getDeclaredField(fieldName);
        assertThat(field.getAnnotation(ExcelProperty.class).converter()).isEqualTo(MoneyConvert.class);
    }

    private static TradeOrderItemDO.Property property(String name, String value) {
        TradeOrderItemDO.Property property = new TradeOrderItemDO.Property();
        property.setPropertyName(name);
        property.setValueName(value);
        return property;
    }
}
