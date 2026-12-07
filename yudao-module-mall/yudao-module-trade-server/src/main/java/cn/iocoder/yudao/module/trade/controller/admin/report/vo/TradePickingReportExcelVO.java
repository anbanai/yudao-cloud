package cn.iocoder.yudao.module.trade.controller.admin.report.vo;

import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.net.URL;

@Data
public class TradePickingReportExcelVO {
    @ExcelProperty("序号")
    private Integer index;
    @ExcelProperty("商品图片")
    private URL picUrl;
    @ExcelProperty("商品名称")
    private String productName;
    @ExcelProperty("销售属性")
    private String properties;
    @ExcelProperty("商家编码")
    private String barCode;
    @ExcelProperty("订单数")
    private Integer orderCount;
    @ExcelProperty("备货数量")
    private Integer quantity;
}
