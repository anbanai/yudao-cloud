package cn.iocoder.yudao.module.member.service.level;

import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;

import java.util.Comparator;
import java.util.List;

final class MemberLevelConsumptionPolicy {

    private MemberLevelConsumptionPolicy() {
    }

    static MemberLevelDO findHighestLevel(List<MemberLevelDO> levels, int consumption) {
        return levels.stream()
                .filter(level -> level.getConsumptionThreshold() != null
                        && consumption >= level.getConsumptionThreshold())
                .max(Comparator.comparing(MemberLevelDO::getLevel))
                .orElse(null);
    }
}
