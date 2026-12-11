package cn.iocoder.yudao.module.promotion.dal.mysql.combination;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.promotion.controller.admin.combination.vo.activity.CombinationActivityPageReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationActivityDO;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 拼团活动 Mapper
 *
 * @author HUIHUI
 */
@Mapper
public interface CombinationActivityMapper extends BaseMapperX<CombinationActivityDO> {

    default PageResult<CombinationActivityDO> selectPage(CombinationActivityPageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<CombinationActivityDO>()
                .likeIfPresent(CombinationActivityDO::getName, reqVO.getName())
                .eqIfPresent(CombinationActivityDO::getStatus, reqVO.getStatus())
                .orderByDesc(CombinationActivityDO::getId));
    }

    default List<CombinationActivityDO> selectListByStatus(Integer status) {
        return selectList(CombinationActivityDO::getStatus, status);
    }

    default PageResult<CombinationActivityDO> selectPage(PageParam pageParam, Integer status, List<Long> availableSpuIds) {
        return selectPage(pageParam, appQuery(status)
                .in(CombinationActivityDO::getSpuId, availableSpuIds)
                .orderByDesc(CombinationActivityDO::getId));
    }

    default List<Long> selectAppSpuIds(Integer status) {
        return selectList(appQuery(status).select(CombinationActivityDO::getSpuId)).stream()
                .map(CombinationActivityDO::getSpuId).distinct().toList();
    }

    default LambdaQueryWrapper<CombinationActivityDO> appQuery(Integer status) {
        return new LambdaQueryWrapperX<CombinationActivityDO>()
                .eq(CombinationActivityDO::getStatus, status);
    }

    default CombinationActivityDO selectBySpuIdAndStatusAndNow(Long spuId, Integer status) {
        return selectOne(ongoingBySpuIdsQuery(List.of(spuId), status));
    }

    default List<CombinationActivityDO> selectOngoingBySpuIds(Collection<Long> spuIds, Integer status) {
        return selectList(ongoingBySpuIdsQuery(spuIds, status).orderByAsc(CombinationActivityDO::getId));
    }

    default LambdaQueryWrapper<CombinationActivityDO> ongoingBySpuIdsQuery(Collection<Long> spuIds, Integer status) {
        LocalDateTime now = LocalDateTime.now();
        return new LambdaQueryWrapperX<CombinationActivityDO>()
                .in(CombinationActivityDO::getSpuId, spuIds).eq(CombinationActivityDO::getStatus, status)
                .lt(CombinationActivityDO::getStartTime, now).gt(CombinationActivityDO::getEndTime, now);
    }

}