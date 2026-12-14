package cn.iocoder.yudao.module.member.dal.dataobject.signin;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

/** 签到活动规则。 */
@TableName("member_sign_in_rule")
@KeySequence("member_sign_in_rule_seq")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberSignInRuleDO extends BaseDO {
    @TableId
    private Long id;
    /** 1 日签到，2 周期签到。 */
    private Integer mode;
    /** 1 自然月，2 自定义天数。 */
    private Integer cycleType;
    private Integer cycleDays;
    private Integer dailyPoint;
    private Integer dailyExperience;
    /** 规则说明。 */
    private String ruleDescription;
    /** 是否开启首页每日首次访问弹窗，0 开启，1 关闭。 */
    private Integer entryEnabled;
    private Integer status;
}
