package cn.iocoder.yudao.module.member.dal.dataobject.signin;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.time.LocalDate;

/** 连续签到奖励领取记录。 */
@TableName("member_sign_in_reward_record")
@KeySequence("member_sign_in_reward_record_seq")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberSignInRewardRecordDO extends BaseDO {
    @TableId
    private Long id;
    private Long userId;
    private Long rewardId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private Long signInRecordId;
}
