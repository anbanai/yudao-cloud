package cn.iocoder.yudao.module.member.dal.mysql.signin;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.MemberSignInRewardDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface MemberSignInRewardMapper extends BaseMapperX<MemberSignInRewardDO> {

    @Delete("DELETE FROM member_sign_in_reward WHERE id = #{id}")
    int deletePhysicalById(@Param("id") Long id);

    default List<MemberSignInRewardDO> selectAllListByRuleId(Long ruleId) {
        return selectList(new LambdaQueryWrapperX<MemberSignInRewardDO>()
                .eq(MemberSignInRewardDO::getRuleId, ruleId)
                .orderByAsc(MemberSignInRewardDO::getContinuousDay));
    }

    default List<MemberSignInRewardDO> selectListByRuleId(Long ruleId) {
        return selectList(new LambdaQueryWrapperX<MemberSignInRewardDO>()
                .eq(MemberSignInRewardDO::getRuleId, ruleId)
                .eq(MemberSignInRewardDO::getStatus, 0)
                .orderByAsc(MemberSignInRewardDO::getContinuousDay));
    }
}
