package cn.iocoder.yudao.module.trade.dal.mysql.logistics;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import org.apache.ibatis.annotations.Mapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Mapper
public interface TradeLogisticsPrintDeviceMapper extends BaseMapperX<TradeLogisticsPrintDeviceDO> {

    @TenantIgnore
    default TradeLogisticsPrintDeviceDO selectByTokenHashIgnoreTenant(String tokenHash) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsPrintDeviceDO>()
                .eq(TradeLogisticsPrintDeviceDO::getTokenHash, tokenHash)
                .last("LIMIT 1"));
    }

    default TradeLogisticsPrintDeviceDO selectByIdAndMerchantId(Long id, Long merchantId) {
        return selectOne(TradeLogisticsPrintDeviceDO::getId, id, TradeLogisticsPrintDeviceDO::getMerchantId, merchantId);
    }

    default TradeLogisticsPrintDeviceDO selectByIdAndMerchantScope(Long id, Long merchantId) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsPrintDeviceDO>()
                .eq(TradeLogisticsPrintDeviceDO::getId, id)
                .and(wrapper -> {
                    if (merchantId == null) {
                        wrapper.isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
                    } else {
                        wrapper.eq(TradeLogisticsPrintDeviceDO::getMerchantId, merchantId)
                                .or().isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
                    }
                }));
    }

    default List<TradeLogisticsPrintDeviceDO> selectListByMerchantId(Long merchantId) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsPrintDeviceDO>()
                .and(wrapper -> {
                    if (merchantId == null) {
                        wrapper.isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
                    } else {
                        wrapper.eq(TradeLogisticsPrintDeviceDO::getMerchantId, merchantId)
                                .or().isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
                    }
                })
                .orderByDesc(TradeLogisticsPrintDeviceDO::getId));
    }

    default TradeLogisticsPrintDeviceDO selectDefaultEnabled(Long merchantId) {
        LambdaQueryWrapper<TradeLogisticsPrintDeviceDO> wrapper = new LambdaQueryWrapperX<>();
        addMerchantScope(wrapper, merchantId);
        return selectOne(wrapper
                .eq(TradeLogisticsPrintDeviceDO::getStatus, 0)
                .eq(TradeLogisticsPrintDeviceDO::getDefaultFlag, true)
                .last("LIMIT 1"));
    }

    default TradeLogisticsPrintDeviceDO selectOnlineEnabled(Long merchantId, LocalDateTime onlineAfter) {
        return selectOne(onlineEnabledQuery(merchantId, onlineAfter).last("LIMIT 1"));
    }

    default List<TradeLogisticsPrintDeviceDO> selectNamesByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapperX<TradeLogisticsPrintDeviceDO>()
                .select(TradeLogisticsPrintDeviceDO::getId, TradeLogisticsPrintDeviceDO::getDeviceName)
                .in(TradeLogisticsPrintDeviceDO::getId, ids));
    }

    default List<TradeLogisticsPrintDeviceDO> selectOnlineSharedList(LocalDateTime onlineAfter) {
        return selectList(onlineEnabledQuery(null, onlineAfter)
                .select(TradeLogisticsPrintDeviceDO::getId, TradeLogisticsPrintDeviceDO::getDeviceName,
                        TradeLogisticsPrintDeviceDO::getDeviceCode));
    }

    private static LambdaQueryWrapper<TradeLogisticsPrintDeviceDO> onlineEnabledQuery(Long merchantId,
                                                                                      LocalDateTime onlineAfter) {
        LambdaQueryWrapper<TradeLogisticsPrintDeviceDO> wrapper = new LambdaQueryWrapperX<>();
        addMerchantScope(wrapper, merchantId);
        return wrapper.eq(TradeLogisticsPrintDeviceDO::getStatus, 0)
                .ge(TradeLogisticsPrintDeviceDO::getLastPollTime, onlineAfter)
                .le(TradeLogisticsPrintDeviceDO::getLastPollTime, LocalDateTime.now())
                .isNull(TradeLogisticsPrintDeviceDO::getEnrollmentKey)
                .notLikeRight(TradeLogisticsPrintDeviceDO::getDeviceCode, "pending-")
                .orderByDesc(TradeLogisticsPrintDeviceDO::getDefaultFlag)
                .orderByDesc(TradeLogisticsPrintDeviceDO::getLastPollTime);
    }

    default List<TradeLogisticsPrintDeviceDO> selectListAll() {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsPrintDeviceDO>().orderByDesc(TradeLogisticsPrintDeviceDO::getId));
    }

    default TradeLogisticsPrintDeviceDO selectPendingEnrollmentForUpdate(Long merchantId) {
        LambdaQueryWrapper<TradeLogisticsPrintDeviceDO> wrapper = new LambdaQueryWrapperX<>();
        addMerchantScope(wrapper, merchantId);
        return selectOne(wrapper
                .eq(TradeLogisticsPrintDeviceDO::getEnrollmentKey, "ACTIVE")
                .last("LIMIT 1 FOR UPDATE"));
    }

    default void updateSettings(TradeLogisticsPrintDeviceDO device) {
        LambdaUpdateWrapper<TradeLogisticsPrintDeviceDO> wrapper = new LambdaUpdateWrapper<TradeLogisticsPrintDeviceDO>()
                .eq(TradeLogisticsPrintDeviceDO::getId, device.getId())
                .set(TradeLogisticsPrintDeviceDO::getPrinterName, device.getPrinterName())
                .set(TradeLogisticsPrintDeviceDO::getStatus, device.getStatus())
                .set(TradeLogisticsPrintDeviceDO::getDefaultFlag, device.getDefaultFlag());
        if (device.getMerchantId() == null) {
            wrapper.isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
        } else {
            wrapper.eq(TradeLogisticsPrintDeviceDO::getMerchantId, device.getMerchantId());
        }
        update(null, wrapper);
    }

    default void clearDefault(Long merchantId, Long exceptId) {
        LambdaUpdateWrapper<TradeLogisticsPrintDeviceDO> wrapper = new LambdaUpdateWrapper<TradeLogisticsPrintDeviceDO>()
                .ne(exceptId != null, TradeLogisticsPrintDeviceDO::getId, exceptId)
                .set(TradeLogisticsPrintDeviceDO::getDefaultFlag, false);
        if (merchantId == null) {
            wrapper.isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
        } else {
            wrapper.eq(TradeLogisticsPrintDeviceDO::getMerchantId, merchantId);
        }
        update(null, wrapper);
    }

    private static void addMerchantScope(LambdaQueryWrapper<TradeLogisticsPrintDeviceDO> wrapper, Long merchantId) {
        if (merchantId == null) {
            wrapper.isNull(TradeLogisticsPrintDeviceDO::getMerchantId);
        } else {
            wrapper.eq(TradeLogisticsPrintDeviceDO::getMerchantId, merchantId);
        }
    }

    @TenantIgnore
    default int bindPendingDevice(Long id, String tokenHash, String deviceCode, String deviceName) {
        return update(null, new LambdaUpdateWrapper<TradeLogisticsPrintDeviceDO>()
                .eq(TradeLogisticsPrintDeviceDO::getId, id)
                .eq(TradeLogisticsPrintDeviceDO::getTokenHash, tokenHash)
                .eq(TradeLogisticsPrintDeviceDO::getStatus, 0)
                .eq(TradeLogisticsPrintDeviceDO::getEnrollmentKey, "ACTIVE")
                .set(TradeLogisticsPrintDeviceDO::getDeviceCode, deviceCode)
                .set(TradeLogisticsPrintDeviceDO::getDeviceName, deviceName)
                .set(TradeLogisticsPrintDeviceDO::getEnrollmentKey, null));
    }
}
