package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import cn.iocoder.yudao.framework.excel.core.convert.MoneyConvert;
import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TradeOrderExcelVO {

    @ExcelProperty("订单号")
    private String no;
    @ExcelProperty("订单状态")
    private String status;
    @ExcelProperty("订单类型")
    private String type;
    @ExcelProperty("订单来源")
    private String terminal;
    @ExcelProperty("履约商家")
    private String merchantName;
    @ExcelProperty("履约单号")
    private String subOrderNo;
    @ExcelProperty("发货档案")
    private String shippingCardName;
    @ExcelProperty("订单创建时间")
    private LocalDateTime createTime;
    @ExcelProperty("店铺优惠方式")
    private String storeDiscountMethod;
    @ExcelProperty("收货人手机号")
    private String receiverMobile;
    @ExcelProperty("收货人姓名")
    private String receiverName;
    @ExcelProperty("收货地址")
    private String receiverAddress;
    @ExcelProperty("买家备注")
    private String userRemark;
    @ExcelProperty("会员手机号")
    private String memberMobile;
    @ExcelProperty("买家会员等级")
    private String memberLevel;
    @ExcelProperty("用户昵称")
    private String userNickname;
    @ExcelProperty("用户 UID")
    private Long userId;
    @ExcelProperty("商家订单备注")
    private String merchantRemark;
    @ExcelProperty("商品名称")
    private String spuName;
    @ExcelProperty("SKU 编号")
    private Long skuId;
    @ExcelProperty("商品规格")
    private String productProperties;
    @ExcelProperty("购买数量")
    private Integer productCount;
    @ExcelProperty(value = "商品单价", converter = MoneyConvert.class)
    private Integer productPrice;
    @ExcelProperty("商品分类")
    private String productCategory;
    @ExcelProperty("商品分组")
    private String productGroup;

}
