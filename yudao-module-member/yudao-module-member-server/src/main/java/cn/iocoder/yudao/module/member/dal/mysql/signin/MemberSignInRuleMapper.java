package cn.iocoder.yudao.module.member.dal.mysql.signin;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.MemberSignInRuleDO;
import org.apache.ibatis.annotations.Mapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

@Mapper
public interface MemberSignInRuleMapper extends BaseMapperX<MemberSignInRuleDO> {
    default MemberSignInRuleDO selectEnabled() {
        return selectOne(new LambdaQueryWrapper<MemberSignInRuleDO>()
                .eq(MemberSignInRuleDO::getStatus, 0)
                .last("LIMIT 1"));
    }

    default MemberSignInRuleDO selectConfigured() {
        return selectOne(new LambdaQueryWrapper<MemberSignInRuleDO>()
                .orderByDesc(MemberSignInRuleDO::getId)
                .last("LIMIT 1"));
    }
}
