package cn.iocoder.yudao.module.member.service.level;

import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MemberLevelConsumptionPolicyTest {

    @Test
    void testFindHighestLevelWithinConfiguredConsumption() {
        List<MemberLevelDO> levels = List.of(
                MemberLevelDO.builder().id(1L).level(1).consumptionThreshold(0).build(),
                MemberLevelDO.builder().id(2L).level(2).consumptionThreshold(100).build(),
                MemberLevelDO.builder().id(3L).level(3).consumptionThreshold(500).build());

        MemberLevelDO result = MemberLevelConsumptionPolicy.findHighestLevel(levels, 250);

        assertEquals(2, result.getLevel());
    }

    @Test
    void testFindHighestLevelWhenSpendIsBelowEntryThreshold() {
        List<MemberLevelDO> levels = List.of(
                MemberLevelDO.builder().id(1L).level(1).consumptionThreshold(100).build(),
                MemberLevelDO.builder().id(2L).level(2).consumptionThreshold(500).build());

        MemberLevelDO result = MemberLevelConsumptionPolicy.findHighestLevel(levels, 50);

        assertNull(result);
    }
}
