package cn.iocoder.yudao.module.member.dal.dataobject.signin;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

/** 连续签到奖励。 */
@TableName("member_sign_in_reward")
@KeySequence("member_sign_in_reward_seq")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberSignInRewardDO extends BaseDO {
    @TableId
    private Long id;
    private Long ruleId;
    private Integer continuousDay;
    private Integer point;
    private Integer experience;
    /** 0 无限次，1 每周期一次。 */
    private Integer claimLimit;
    private Integer status;
}
