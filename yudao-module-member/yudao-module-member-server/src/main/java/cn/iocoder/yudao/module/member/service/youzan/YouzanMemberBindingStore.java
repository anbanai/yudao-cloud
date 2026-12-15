package cn.iocoder.yudao.module.member.service.youzan;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class YouzanMemberBindingStore {

    private final JdbcTemplate jdbc;

    /** A null source is represented by zero because MySQL unique indexes allow repeated NULL values. */
    public Long findUser(Long merchantId, String mobileHash, boolean lock) {
        List<Long> users = jdbc.queryForList("""
                SELECT user_id FROM member_youzan_member_binding
                WHERE tenant_id = ? AND merchant_id = ? AND mobile_hash = ? AND deleted = 0
                """ + (lock ? " FOR UPDATE" : ""), Long.class,
                TenantContextHolder.getRequiredTenantId(), sourceId(merchantId), mobileHash);
        if (users.size() > 1) throw new IllegalStateException("来源手机号关联重复");
        return users.isEmpty() ? null : users.get(0);
    }

    /** Called only after matching the locked member's mobile or verifying and binding it. */
    public void bindToMatchedMember(Long merchantId, String mobileHash, long userId) {
        jdbc.update("""
                INSERT INTO member_youzan_member_binding (tenant_id, merchant_id, mobile_hash, user_id)
                VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE user_id = ?, deleted = 0
                """, TenantContextHolder.getRequiredTenantId(), sourceId(merchantId), mobileHash, userId, userId);
    }

    private long sourceId(Long merchantId) {
        return merchantId == null ? 0L : merchantId;
    }
}
