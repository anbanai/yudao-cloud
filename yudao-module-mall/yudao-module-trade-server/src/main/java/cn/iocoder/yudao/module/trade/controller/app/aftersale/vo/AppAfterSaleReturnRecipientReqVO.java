package cn.iocoder.yudao.module.trade.controller.app.aftersale.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "用户 App - 本次售后的退货收件地址")
public class AppAfterSaleReturnRecipientReqVO {

    @NotBlank
    @Size(max = 64)
    private String name;
    @NotBlank
    @Pattern(regexp = "^(1\\d{10}|0\\d{2,3}-?\\d{7,8}(-\\d{1,6})?)$", message = "请输入正确的手机号或固定电话")
    private String phone;
    @NotBlank
    @Size(max = 64)
    private String provinceName;
    @NotBlank
    @Size(max = 64)
    private String cityName;
    @NotBlank
    @Size(max = 64)
    private String districtName;
    @NotBlank
    @Size(max = 255)
    private String detailAddress;

}
