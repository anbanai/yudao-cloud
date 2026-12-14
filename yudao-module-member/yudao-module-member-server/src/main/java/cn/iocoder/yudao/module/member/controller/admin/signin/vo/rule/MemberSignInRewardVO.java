package cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule;

import cn.iocoder.yudao.framework.common.validation.InEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

@Data
public class MemberSignInRewardVO {
    private Long id;
    @NotNull
    @Positive
    private Integer continuousDay;
    @NotNull
    @PositiveOrZero
    private Integer point;
    @NotNull
    @PositiveOrZero
    private Integer experience;
    @Schema(description = "0 无限次，1 每周期一次")
    @NotNull
    private Integer claimLimit;
    @NotNull
    @InEnum(cn.iocoder.yudao.framework.common.enums.CommonStatusEnum.class)
    private Integer status;
}
