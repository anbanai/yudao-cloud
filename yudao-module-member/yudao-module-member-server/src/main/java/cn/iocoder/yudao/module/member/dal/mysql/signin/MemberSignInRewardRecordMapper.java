package cn.iocoder.yudao.module.member.dal.mysql.signin;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.MemberSignInRewardRecordDO;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDate;

@Mapper
public interface MemberSignInRewardRecordMapper extends BaseMapperX<MemberSignInRewardRecordDO> {
    default boolean exists(Long userId, Long rewardId, LocalDate periodStart, LocalDate periodEnd) {
        return selectCount(new LambdaQueryWrapperX<MemberSignInRewardRecordDO>()
                .eq(MemberSignInRewardRecordDO::getUserId, userId)
                .eq(MemberSignInRewardRecordDO::getRewardId, rewardId)
                .eq(MemberSignInRewardRecordDO::getPeriodStart, periodStart)
                .eq(MemberSignInRewardRecordDO::getPeriodEnd, periodEnd)) > 0;
    }
}
