package cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.validation.InEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class MemberSignInRuleBaseVO {
    @Schema(description = "签到模式，1 日签到，2 周期签到", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull
    private Integer mode;
    @Schema(description = "周期类型，1 自然月，2 自定义天数", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull
    private Integer cycleType;
    @Schema(description = "自定义周期天数")
    private Integer cycleDays;
    @NotNull
    @PositiveOrZero
    private Integer dailyPoint;
    @NotNull
    @PositiveOrZero
    private Integer dailyExperience;
    @Size(max = 2000)
    private String ruleDescription;
    @NotNull
    @InEnum(CommonStatusEnum.class)
    private Integer entryEnabled;
    @NotNull
    @InEnum(CommonStatusEnum.class)
    private Integer status;
    @AssertTrue(message = "签到模式或周期类型不合法")
    public boolean isCycleValid() {
        return (mode != null && (mode == 1 || mode == 2))
                && (cycleType != null && (cycleType == 1 || cycleType == 2))
                && (cycleType != 2 || (cycleDays != null && cycleDays > 0));
    }
}
