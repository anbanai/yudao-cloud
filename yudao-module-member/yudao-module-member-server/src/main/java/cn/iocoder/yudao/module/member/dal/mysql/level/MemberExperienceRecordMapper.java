package cn.iocoder.yudao.module.member.dal.mysql.level;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.experience.MemberExperienceRecordPageReqVO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberExperienceRecordDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

/**
 * 会员经验记录 Mapper
 *
 * @author owen
 */
@Mapper
public interface MemberExperienceRecordMapper extends BaseMapperX<MemberExperienceRecordDO> {

    String NET_CONSUMPTION_SINCE = "SELECT COALESCE(SUM(experience), 0) FROM member_experience_record "
            + "WHERE user_id = #{userId} AND deleted = FALSE AND biz_type IN (11, 12, 13, 14) "
            + "AND create_time >= #{startTime}";

    @Select("SELECT COALESCE(SUM(experience), 0) FROM member_experience_record "
            + "WHERE user_id = #{userId} AND deleted = FALSE AND biz_type IN (11, 12, 13, 14)")
    Long selectLifetimeNetConsumption(@Param("userId") Long userId);

    @Select(NET_CONSUMPTION_SINCE)
    Long selectNetConsumptionSince(@Param("userId") Long userId,
                                      @Param("startTime") LocalDateTime startTime);

    @Select(NET_CONSUMPTION_SINCE + " AND create_time < #{endTime}")
    Long selectNetConsumptionBetween(@Param("userId") Long userId,
                                        @Param("startTime") LocalDateTime startTime,
                                        @Param("endTime") LocalDateTime endTime);

    default boolean hasOrderRecord(Long userId, Integer bizType, String bizId) {
        return selectFirstOneForUpdate(new LambdaQueryWrapper<MemberExperienceRecordDO>()
                .eq(MemberExperienceRecordDO::getUserId, userId)
                .eq(MemberExperienceRecordDO::getBizType, bizType)
                .eq(MemberExperienceRecordDO::getBizId, bizId)) != null;
    }

    default PageResult<MemberExperienceRecordDO> selectPage(MemberExperienceRecordPageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<MemberExperienceRecordDO>()
                .eqIfPresent(MemberExperienceRecordDO::getUserId, reqVO.getUserId())
                .eqIfPresent(MemberExperienceRecordDO::getBizId, reqVO.getBizId())
                .eqIfPresent(MemberExperienceRecordDO::getBizType, reqVO.getBizType())
                .eqIfPresent(MemberExperienceRecordDO::getTitle, reqVO.getTitle())
                .betweenIfPresent(MemberExperienceRecordDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(MemberExperienceRecordDO::getId));
    }

    default PageResult<MemberExperienceRecordDO> selectPage(Long userId, PageParam pageParam) {
        return selectPage(pageParam, new LambdaQueryWrapper<MemberExperienceRecordDO>()
                .eq(MemberExperienceRecordDO::getUserId, userId)
                .orderByDesc(MemberExperienceRecordDO::getId));
    }
}
