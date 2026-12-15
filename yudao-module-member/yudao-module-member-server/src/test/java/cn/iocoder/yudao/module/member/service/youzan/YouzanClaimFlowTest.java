package cn.iocoder.yudao.module.member.service.youzan;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.controller.app.user.AppYouzanClaimController;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppMemberUserUpdateMobileByWeixinReqVO;
import cn.iocoder.yudao.module.member.service.importing.*;
import cn.iocoder.yudao.module.member.service.level.*;
import cn.iocoder.yudao.module.member.service.point.RecoveredPointCreditService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.member.service.user.MemberMobileVerified;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import cn.iocoder.yudao.module.member.service.config.MemberConfigService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.jdbc.Sql;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.CLAIM_REVIEW_REQUIRED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Import({YouzanAssetClaimService.class, YouzanClaimStore.class, YouzanMemberBindingStore.class, RecoveredPointCreditService.class,
        MemberLevelServiceImpl.class, MemberLevelRecordServiceImpl.class, MemberYouzanImportService.class,
        YouzanClaimFlowTest.JdbcConfig.class, AppYouzanClaimController.class})
@TestPropertySource(properties = {"yudao.member.youzan.claim-source.1=9", "mybatis-plus.encryptor.password=synthetic-key-01"})
@Sql(statements="SELECT 1", executionPhase=Sql.ExecutionPhase.AFTER_TEST_METHOD)
class YouzanClaimFlowTest extends BaseDbUnitTest {
    static class JdbcConfig {
        @Bean JdbcTemplate jdbcTemplate(DataSource source) { return new JdbcTemplate(source); }
        @Bean @Lazy(false) com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor tenantInterceptor(
                com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor interceptor) {
            return new cn.iocoder.yudao.framework.tenant.config.YudaoTenantAutoConfiguration()
                    .tenantLineInnerInterceptor(new cn.iocoder.yudao.framework.tenant.config.TenantProperties(), interceptor);
        }
    }
    static final String PORT = System.getenv("CMP175_MYSQL_CONTAINER_PORT");
    @DynamicPropertySource static void disposableDatabase(DynamicPropertyRegistry props) {
        if (PORT == null) {
            props.add("spring.datasource.url", () -> "jdbc:h2:mem:cmp175;MODE=MYSQL;DATABASE_TO_UPPER=false;NON_KEYWORDS=value;");
        } else {
            int port = Integer.parseInt(PORT);
            if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid local test port");
            props.add("spring.datasource.url", () -> "jdbc:mysql://127.0.0.1:"+port+"/cmp175_ephemeral?useSSL=false&allowPublicKeyRetrieval=true");
            props.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
            props.add("spring.datasource.username", () -> "cmp175_fixture");
            props.add("spring.datasource.password", () -> System.getenv("CMP175_FIXTURE_PASSWORD"));
            props.add("spring.sql.init.mode", () -> "never");
        }
    }
    @Resource JdbcTemplate jdbc;
    @Resource ApplicationEventPublisher events;
    @Resource PlatformTransactionManager transactions;
    @Resource MemberUserMapper users;
    @Resource MemberYouzanImportService imports;
    @Resource YouzanAssetClaimService claims;
    @Resource AppYouzanClaimController endpoint;
    @Resource MemberLevelService levelService;
    @MockBean WeixinClaimIdentityService weixin;
    @MockBean MemberUserService profiles;
    @MockBean MemberConfigService memberConfig;
    @MockBean MemberExperienceRecordService experience;
    private static final String MOBILE = "13800000001";

    @BeforeEach void seed() throws Exception {
        TenantContextHolder.setTenantId(1L);
        String tables = Files.readString(Path.of("../../sql/mysql/member_youzan_import.sql")).split("INSERT INTO `system_menu`")[0];
        for (String ddl : tables.replace("b'0'", "false").split(";")) if (!ddl.isBlank()) jdbc.execute(ddl);
        if (PORT == null) {
            jdbc.execute("alter table member_youzan_import_batch add column if not exists update_points boolean default true not null");
            jdbc.execute("alter table member_youzan_import_batch add column if not exists update_level boolean default true not null");
            jdbc.execute("alter table member_youzan_point_snapshot alter column merchant_id drop not null");
            jdbc.execute("alter table member_youzan_point_snapshot add column if not exists claimed_user_id bigint");
            jdbc.execute("alter table member_youzan_point_snapshot add column if not exists claimed_at timestamp");
            jdbc.execute("alter table member_youzan_point_snapshot add column if not exists claimed_upgrade_name varchar(64)");
            jdbc.execute("alter table member_youzan_point_snapshot add column if not exists update_points boolean default true not null");
            jdbc.execute("alter table member_youzan_point_snapshot add column if not exists update_level boolean default true not null");
            jdbc.execute("alter table member_youzan_point_snapshot drop constraint if exists uk_youzan_snapshot_tenant_mobile");
            jdbc.execute("ALTER TABLE member_user ADD COLUMN IF NOT EXISTS lifetime_consumption BIGINT NOT NULL DEFAULT 0");
            jdbc.execute("ALTER TABLE member_user ADD COLUMN IF NOT EXISTS level_cycle_start_time TIMESTAMP NULL");
        }
        jdbc.execute("CREATE TABLE IF NOT EXISTS member_youzan_member_binding (id BIGINT AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, merchant_id BIGINT NOT NULL DEFAULT 0, mobile_hash CHAR(64) NOT NULL, user_id BIGINT NOT NULL, deleted BOOLEAN NOT NULL DEFAULT FALSE, create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP, UNIQUE (tenant_id, merchant_id, mobile_hash))");
        jdbc.execute("create table if not exists member_point_record(id bigint auto_increment primary key,user_id bigint,biz_type int,biz_id varchar(64),point int,total_point int,title varchar(64),description varchar(255),status int,effective_time timestamp,point_calculate_price int,point_give_base int,point_give_multiplier int,creator varchar(64),updater varchar(64),create_time timestamp,update_time timestamp,deleted boolean default false,tenant_id bigint default 1)");
        jdbc.execute("create table if not exists member_level_record(id bigint auto_increment primary key,user_id bigint,level_id bigint,level int,discount_percent int,experience int,user_experience int,remark varchar(255),description varchar(255),creator varchar(64),updater varchar(64),create_time timestamp,update_time timestamp,deleted boolean default false,tenant_id bigint default 1)");
        if (PORT == null) {
            jdbc.execute("alter table member_point_record add column if not exists youzan_recovery_source varchar(255) generated always as (case when biz_type=3 then biz_id end)");
            jdbc.execute("create unique index if not exists uk_youzan_recovery_source on member_point_record(tenant_id,youzan_recovery_source)");
        }
        for (String table : List.of("member_user","member_level","member_youzan_import_grant","member_youzan_member_binding","member_youzan_point_snapshot","member_youzan_import_batch","member_point_record","member_level_record","member_point_batch")) jdbc.update("delete from " + table);
        jdbc.update("insert into member_youzan_import_grant values(1,9,2)");
        for (int tier = 1; tier <= 5; tier++) jdbc.update("insert into member_level (id,name,level,consumption_threshold,discount_percent,icon,background_url,tenant_id) values(?,?,?,?,100,'','',1)", 100+tier,"L"+tier,tier,new int[]{0,100,1000,5000,10000}[tier-1]);
        jdbc.update("insert into member_user(id,mobile,status,register_ip,experience,level_id,point,tenant_id) values(11,'',0,'test',120,102,30,1)");
        when(profiles.getUserForUpdate(11L)).thenAnswer(call -> users.selectByIdForUpdate(11L));
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var batch = imports.preview(csvUpload(MOBILE, "L3", "100"), 9L);
            assertEquals(1,imports.confirm(batch.batchId()).importedRows());
        }
        assertEquals(30,scalar("select point from member_user where id=11"));
        assertEquals(0,scalar("select restore_status from member_youzan_point_snapshot"));
    }


    @Test void linkedMemberReceivesLaterImportsAutomaticallyAndOnlyOnce() throws Exception {
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            // @BeforeEach imports the first batch; first authorization links it to this member.
            assertEquals(100, claims.recover(11L, MOBILE).addedPoint());
            assertEquals(130, scalar("select point from member_user where id=11"));

            var second = imports.preview(csvUpload(MOBILE, "L2", "25"), 9L);
            var applied = imports.confirm(second.batchId());
            assertEquals(1, applied.importedRows());
            assertEquals(155, scalar("select point from member_user where id=11"));
            assertEquals(2, scalar("select count(*) from member_point_record where user_id=11 and biz_type=3"));
            assertEquals(2, scalar("select count(*) from member_youzan_point_snapshot where restore_status=1 and claimed_user_id=11"));
            assertEquals(103, scalar("select level_id from member_user where id=11"));
            assertEquals(applied, imports.confirm(second.batchId()));
            assertEquals(155, scalar("select point from member_user where id=11"));
        }
    }

    @AfterEach void clear() { TenantContextHolder.clear(); }
    int scalar(String sql) { return jdbc.queryForObject(sql,Integer.class); }
    void assertPaid() {
        assertEquals(130,scalar("select point from member_user where id=11"));
        assertEquals(120,scalar("select experience from member_user where id=11"));
        assertEquals(103,scalar("select level_id from member_user where id=11"));
        assertEquals(103,scalar("select recovered_floor_level_id from member_user where id=11"));
        assertEquals(1,scalar("select count(*) from member_point_record where user_id=11 and point=100 and total_point=130"));
        assertEquals(1,scalar("select count(*) from member_point_batch where user_id=11 and remaining_point=100 and expire_time>earned_time"));
        assertEquals(1,scalar("select count(*) from member_level_record where user_id=11 and experience=0"));
        assertEquals(1,scalar("select count(*) from member_youzan_point_snapshot where restore_status=1 and claimed_user_id=11 and claimed_at is not null"));
    }

    private void addHistory(long owner, long tenant, int type, int amount, String sourceId) {
        jdbc.update("insert into member_point_record(user_id,tenant_id,biz_type,biz_id,point,total_point,title) values(?,?,?,?,?,?,?)",
                owner, tenant, type, sourceId, amount, 30 + amount, "fixture");
    }

    private String snapshotId() {
        return Long.toString(jdbc.queryForObject("select id from member_youzan_point_snapshot", Long.class));
    }

    private void assertConflictWithoutChanges() {
        var history = jdbc.queryForList("select * from member_point_record order by id");
        var accounts = jdbc.queryForList("select * from member_user order by id");
        var snapshot = jdbc.queryForList("select * from member_youzan_point_snapshot");
        var error = assertThrows(ServiceException.class, () -> claims.recover(11L, MOBILE));
        assertEquals(CLAIM_REVIEW_REQUIRED.getCode(), error.getCode());
        assertEquals(history, jdbc.queryForList("select * from member_point_record order by id"));
        assertEquals(accounts, jdbc.queryForList("select * from member_user order by id"));
        assertEquals(snapshot, jdbc.queryForList("select * from member_youzan_point_snapshot"));
        assertEquals(0, scalar("select count(*) from member_point_batch"));
        assertEquals(0, scalar("select count(*) from member_level_record"));
    }

    @Test void otherAccountsHistoricalCreditBlocksPendingReceipt() {
        jdbc.update("insert into member_user(id,mobile,status,register_ip,point,tenant_id) values(12,'13800000002',0,'test',130,1)");
        addHistory(12, 1, 3, 100, snapshotId());
        assertConflictWithoutChanges();
    }

    @Test void ownZeroHistoryBlocksPendingZeroPointSnapshot() {
        jdbc.update("update member_youzan_point_snapshot set legacy_points=0");
        addHistory(11, 1, 3, 0, snapshotId());
        assertConflictWithoutChanges();
    }

    @Test void cleanZeroPointSnapshotRestoresOnlyLevelAndRetriesReadOnly() {
        jdbc.update("update member_youzan_point_snapshot set legacy_points=0");
        assertEquals(new YouzanAssetClaimService.Result("RESTORED", 0, 0, "L3"), claims.recover(11L, MOBILE));
        var receipt = jdbc.queryForList("select * from member_youzan_point_snapshot");
        assertEquals(new YouzanAssetClaimService.Result("ALREADY_RESTORED", 0, 0, "L3"), claims.recover(11L, MOBILE));
        assertEquals(receipt, jdbc.queryForList("select * from member_youzan_point_snapshot"));
        assertEquals(1, scalar("select count(*) from member_user where id=11 and point=30 and experience=120 and level_id=103 and recovered_floor_level_id=103"));
        assertEquals(1, scalar("select count(*) from member_level_record"));
        assertEquals(0, scalar("select count(*) from member_point_record"));
        assertEquals(0, scalar("select count(*) from member_point_batch"));
    }

    @Test void unrelatedHistoryDoesNotBlockClaim() {
        addHistory(12, 2, 3, 100, snapshotId());
        addHistory(12, 1, 2, 100, snapshotId());
        addHistory(12, 1, 3, 100, "unrelated");
        assertEquals(new YouzanAssetClaimService.Result("RESTORED", 100, 100, "L3"), claims.recover(11L, MOBILE));
        assertPaid();
    }

    @Test void receiptShowsUpgradedLevelAndPreviouslyRecoveredPoints() {
        var first = claims.recover(11L, MOBILE);
        assertEquals("L3", first.upgradedLevelName());
        jdbc.update("update member_youzan_point_snapshot set deleted=1");
        var repeat = claims.recover(11L, MOBILE);
        assertEquals("ALREADY_RESTORED", repeat.status());
        assertEquals("L3", repeat.upgradedLevelName());
        assertEquals(100, repeat.recoveredPoint());
        assertEquals(0, repeat.addedPoint());
    }

    @Test void keepsHigherLevelAndReportsOnlyCreditedPoints() {
        jdbc.update("update member_user set level_id=105 where id=11");
        assertEquals(new YouzanAssetClaimService.Result("RESTORED", 100, 100, null), claims.recover(11L, MOBILE));
        assertEquals(105, scalar("select level_id from member_user where id=11"));
    }

    @Test void incompatibleBoundMobileDoesNotPay() {
        jdbc.update("update member_user set mobile='13800000002' where id=11");
        var error = assertThrows(ServiceException.class, () -> claims.recover(11L, MOBILE));
        assertEquals(1_004_013_000, error.getCode());
        assertEquals(0, scalar("select count(*) from member_point_record"));
    }

    @Test void authorizedEndpointPaysOnce() {
        var request = new AppMemberUserUpdateMobileByWeixinReqVO(); request.setCode("synthetic-code");
        when(weixin.verifiedMobile(request.getCode())).thenReturn(MOBILE);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(11L);
            assertEquals("RESTORED",endpoint.recover(request).getCheckedData().status());
            assertEquals("ALREADY_RESTORED",endpoint.recover(request).getCheckedData().status());
        }
        assertPaid();
    }

    @Test void lastWriteFailureRollsBackEverything() {
        jdbc.execute("alter table member_youzan_point_snapshot add constraint test_stop check (restore_status = 0)");
        try { assertThrows(RuntimeException.class, () -> claims.recover(11L,MOBILE)); }
        finally { jdbc.execute("alter table member_youzan_point_snapshot drop constraint test_stop"); }
        assertEquals("",jdbc.queryForObject("select mobile from member_user where id=11",String.class));
        assertEquals(30,scalar("select point from member_user where id=11"));
        assertEquals(102,scalar("select level_id from member_user where id=11"));
        for (String table : List.of("member_point_record","member_point_batch","member_level_record")) assertEquals(0,scalar("select count(*) from "+table));
        claims.recover(11L,MOBILE); assertPaid();
    }

    @Test void signInPreservesBothRecoveredAndOrdinaryLevels() {
        claims.recover(11L,MOBILE); assertPaid();
        jdbc.update("insert into member_user(id,mobile,status,register_ip,experience,level_id,point,tenant_id) values(12,'',0,'test',120,103,30,2)");
        jdbc.update("update member_user set mobile='fixture',tenant_id=1 where id=12");
        when(profiles.getUserForUpdate(12L)).thenAnswer(call -> users.selectByIdForUpdate(12L));
        doAnswer(call -> jdbc.update("update member_user set level_id=?,experience=? where id=?",call.<Long>getArgument(1),call.<Integer>getArgument(2),call.<Long>getArgument(0)))
                .when(profiles).updateUserLevel(anyLong(),anyLong(),anyInt());
        for (long id : List.of(11L,12L)) levelService.addExperience(id,1,cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum.SIGN_IN,"synthetic-signin");
        assertEquals(103,scalar("select level_id from member_user where id=11"));
        assertEquals(103,scalar("select level_id from member_user where id=12"));
        assertEquals(121,scalar("select experience from member_user where id=11"));
    }

    @Test void concurrentClaimsPayOnce() throws Exception {
        var start = new CountDownLatch(1); var pool = Executors.newFixedThreadPool(2);
        Callable<Integer> request = () -> { TenantContextHolder.setTenantId(1L);
            try { start.await(5,TimeUnit.SECONDS); return claims.recover(11L,MOBILE).addedPoint(); }
            finally { TenantContextHolder.clear(); } };
        try { var first = pool.submit(request); var second = pool.submit(request); start.countDown();
            assertEquals(100,first.get(10,TimeUnit.SECONDS)+second.get(10,TimeUnit.SECONDS)); }
        finally { pool.shutdownNow(); }
        assertPaid();
    }

    private void secondAccount() {
        jdbc.update("insert into member_user(id,mobile,status,register_ip,experience,level_id,point,tenant_id) values(12,CHAR(9),0,'test',120,102,40,1)");
        when(profiles.getUserForUpdate(12L)).thenAnswer(call -> users.selectByIdForUpdate(12L));
    }

    private YouzanAssetClaimService.Result inTenant(long id, String mobile) {
        TenantContextHolder.setTenantId(1L);
        try { return claims.recover(id, mobile); }
        finally { TenantContextHolder.clear(); }
    }

    @Test void differentAccountsCannotBothClaimSameSnapshot() throws Exception {
        secondAccount();
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var fire = new CountDownLatch(1);
        java.util.function.LongFunction<Future<Boolean>> submit = id -> pool.submit(() -> {
            ready.countDown();
            if (!fire.await(5, TimeUnit.SECONDS)) throw new AssertionError("start timed out");
            try { return inTenant(id, MOBILE).equals(new YouzanAssetClaimService.Result("RESTORED", 100, 100, "L3")); }
            catch (ServiceException e) {
                assertEquals(CLAIM_REVIEW_REQUIRED.getCode(), e.getCode());
                return false;
            }
        });
        try {
            var a = submit.apply(11L); var b = submit.apply(12L);
            assertTrue(ready.await(5, TimeUnit.SECONDS)); fire.countDown();
            boolean first = a.get(15, TimeUnit.SECONDS), second = b.get(15, TimeUnit.SECONDS);
            assertNotEquals(first, second);
            long winner = first ? 11 : 12, loser = first ? 12 : 11;
            assertEquals(winner, scalar("select claimed_user_id from member_youzan_point_snapshot where restore_status=1 and claimed_at is not null"));
            assertEquals(first ? 130 : 140, scalar("select point from member_user where id=" + winner));
            assertEquals(first ? 40 : 30, scalar("select point from member_user where id=" + loser));
            assertFalse(org.springframework.util.StringUtils.hasText(jdbc.queryForObject("select mobile from member_user where id=?", String.class, loser)));
            assertEquals(1, scalar("select count(*) from member_user where id=" + loser + " and experience=120 and level_id=102 and recovered_floor_level_id is null"));
            for (String table : List.of("member_point_record", "member_point_batch", "member_level_record")) {
                assertEquals(1, scalar("select count(*) from " + table));
                assertEquals(1, scalar("select count(*) from " + table + " where user_id=" + winner));
            }
        } finally { fire.countDown(); pool.shutdownNow(); }
    }

    @Test void differentSnapshotsCompleteWithoutDuplicateAccounting() throws Exception {
        Assumptions.assumeTrue(PORT != null);
        secondAccount();
        String other = "13800000002";
        String hash = YouzanCustomerImportRules.keyedHash(other, "synthetic-key-01");
        String encrypted = cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler.encrypt(other);
        jdbc.update("insert into member_youzan_point_snapshot (batch_id,merchant_id,mobile_hash,encrypted_mobile,snapshot_hash,legacy_points,mapped_level_id,restore_status,tenant_id) select batch_id,merchant_id,?,?,'fixture-2',70,103,0,tenant_id from member_youzan_point_snapshot", hash, encrypted);
        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2); var fire = new CountDownLatch(1);
        java.util.function.LongFunction<Future<YouzanAssetClaimService.Result>> submit = id -> pool.submit(() -> {
            ready.countDown();
            if (!fire.await(5, TimeUnit.SECONDS)) throw new AssertionError("start timed out");
            return inTenant(id, id == 11L ? MOBILE : other);
        });
        try {
            var a = submit.apply(11L); var b = submit.apply(12L);
            assertTrue(ready.await(5, TimeUnit.SECONDS)); fire.countDown();
            assertEquals(new YouzanAssetClaimService.Result("RESTORED", 100, 100, "L3"), a.get(15, TimeUnit.SECONDS));
            assertEquals(new YouzanAssetClaimService.Result("RESTORED", 70, 70, "L3"), b.get(15, TimeUnit.SECONDS));
            assertEquals(130, scalar("select point from member_user where id=11"));
            assertEquals(110, scalar("select point from member_user where id=12"));
            assertEquals(2, scalar("select count(distinct claimed_user_id) from member_youzan_point_snapshot where restore_status=1 and claimed_at is not null"));
            for (String table : List.of("member_point_record", "member_point_batch", "member_level_record")) {
                assertEquals(2, scalar("select count(*) from " + table));
                assertEquals(2, scalar("select count(distinct user_id) from " + table));
            }
        } finally { fire.countDown(); pool.shutdownNow(); }
    }

    @Test void verifiedDirectMobileRecoversWithoutConfiguredSource() throws Exception {
        jdbc.update("UPDATE member_user SET tenant_id=2 WHERE id=11");
        jdbc.update("UPDATE member_level SET tenant_id=2");
        jdbc.update("UPDATE member_level SET status=1 WHERE level=5");
        TenantContextHolder.setTenantId(2L);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            long batch = imports.preview(csvUpload(MOBILE, "L3", "25"), null).batchId();
            assertEquals("NOT_FOUND", claims.recover(11L, MOBILE).status());
            assertEquals(1, imports.confirm(batch).importedRows());
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(11L);
            when(weixin.verifiedMobile("authorized")).thenReturn(MOBILE);
            var request = new AppMemberUserUpdateMobileByWeixinReqVO();
            request.setCode("authorized");
            assertEquals(new YouzanAssetClaimService.Result("RESTORED", 25, 25, "L3"), endpoint.recover(request).getCheckedData());
            assertEquals("ALREADY_RESTORED", endpoint.recover(request).getCheckedData().status());
        }
        assertEquals(55, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(103, scalar("SELECT level_id FROM member_user WHERE id=11"));
        assertEquals(0, scalar("SELECT restore_status FROM member_youzan_point_snapshot WHERE tenant_id=1"));
    }

    private MockMultipartFile csvUpload(String mobile, String level, String points) {
        String[] row = new String[YouzanCustomerImportRules.HEADERS.size()];
        java.util.Arrays.fill(row, "");
        row[2] = mobile;
        row[8] = level;
        row[11] = points;
        String content = "\uFEFF" + String.join(",", YouzanCustomerImportRules.HEADERS) + "\r\n"
                + String.join(",", row) + "\r\n";
        return new MockMultipartFile("file", "synthetic.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    private void addDirectCopy() {
        jdbc.update("""
                INSERT INTO member_youzan_point_snapshot
                    (batch_id, merchant_id, mobile_hash, encrypted_mobile, snapshot_hash, legacy_points, mapped_level_id, tenant_id)
                SELECT batch_id, NULL, mobile_hash, encrypted_mobile, snapshot_hash, legacy_points, mapped_level_id, tenant_id
                FROM member_youzan_point_snapshot WHERE merchant_id=9
                """);
    }

    @Test void recoveryEntryRequiresReceiptForCurrentTenantUserAndPhone() {
        var account = users.selectById(11L);
        account.setMobile(MOBILE);
        assertFalse(claims.hasCompletedRecovery(account));
        claims.recover(11L, MOBILE);
        assertTrue(claims.hasCompletedRecovery(account));
        addDirectCopy();
        assertTrue(claims.hasCompletedRecovery(account));
        jdbc.update("UPDATE member_youzan_point_snapshot SET legacy_points=200 WHERE merchant_id IS NULL");
        assertTrue(claims.hasCompletedRecovery(account));
        jdbc.update("UPDATE member_youzan_point_snapshot SET deleted=1 WHERE merchant_id IS NULL");
        assertTrue(claims.hasCompletedRecovery(account));
        account.setMobile("13800000098");
        assertFalse(claims.hasCompletedRecovery(account));
        account.setMobile(MOBILE).setId(12L);
        assertFalse(claims.hasCompletedRecovery(account));
        account.setId(11L);
        TenantContextHolder.setTenantId(2L);
        assertFalse(claims.hasCompletedRecovery(account));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE member_youzan_point_snapshot SET encrypted_mobile='invalid' WHERE merchant_id=9",
            "UPDATE member_youzan_point_snapshot SET legacy_points=-1 WHERE merchant_id=9",
            "UPDATE member_point_record SET user_id=12 WHERE biz_type=3",
            "UPDATE member_point_record SET point=0 WHERE biz_type=3",
            "DELETE FROM member_point_record WHERE biz_type=3"
    })
    void inconsistentArchivedReceiptRequiresReviewInOverviewAndClaim(String breakReceipt) {
        claims.recover(11L, MOBILE);
        jdbc.update("UPDATE member_youzan_point_snapshot SET deleted=1 WHERE merchant_id=9");
        jdbc.update(breakReceipt);
        var account = users.selectById(11L);
        assertFalse(claims.hasCompletedRecovery(account));
        assertThrows(ServiceException.class, () -> claims.recover(11L, MOBILE));
        assertEquals(130, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM member_point_batch"));
    }

    @Test void importCreditsExistingMemberByPhoneWithoutPriorClaimBinding() throws Exception {
        jdbc.update("UPDATE member_user SET mobile=? WHERE id=11", MOBILE);

        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var batch = imports.preview(csvUpload(MOBILE, "L3", "100"), null);
            var result = imports.confirm(batch.batchId());
            assertEquals("已匹配会员并到账", result.rows().get(0).outcome());
        }

        assertEquals(130, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(1, scalar("SELECT restore_status FROM member_youzan_point_snapshot WHERE merchant_id IS NULL"));
        assertEquals(11, scalar("SELECT claimed_user_id FROM member_youzan_point_snapshot WHERE merchant_id IS NULL"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void zeroPointImportAtCurrentLevelCompletesRecoveryWithoutCredit(boolean deletedBinding) throws Exception {
        if (deletedBinding) {
            jdbc.update("""
                    INSERT INTO member_youzan_member_binding(tenant_id, merchant_id, mobile_hash, user_id, deleted)
                    SELECT tenant_id, merchant_id, mobile_hash, 12, TRUE FROM member_youzan_point_snapshot
                    """);
        }
        jdbc.update("DELETE FROM member_youzan_point_snapshot");
        jdbc.update("UPDATE member_user SET mobile=? WHERE id=11", MOBILE);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var batch = imports.preview(csvUpload(MOBILE, "L2", "0"), null);
            var result = imports.confirm(batch.batchId());
            assertEquals(result, imports.confirm(batch.batchId()));
        }
        assertTrue(claims.hasCompletedRecovery(users.selectById(11L)));
        assertEquals(new YouzanAssetClaimService.Result("ALREADY_RESTORED", 0, 0, null), claims.recover(11L, MOBILE));
        jdbc.update("UPDATE member_youzan_member_binding SET deleted=TRUE");
        assertFalse(claims.hasCompletedRecovery(users.selectById(11L)));
        assertEquals("ALREADY_RESTORED", claims.recover(11L, MOBILE).status());
        assertTrue(claims.hasCompletedRecovery(users.selectById(11L)));
        assertEquals(0, scalar("SELECT COUNT(*) FROM member_point_record"));
        assertEquals(102, scalar("SELECT level_id FROM member_user WHERE id=11"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void directImportFollowsCurrentMobileOwnerAfterPreviousOwnerUnbinds(boolean alreadyRegistered) throws Exception {
        secondAccount();
        assertEquals(100, claims.recover(12L, MOBILE).addedPoint());
        jdbc.update("UPDATE member_user SET mobile=CHAR(9) WHERE id=12");
        if (alreadyRegistered) {
            jdbc.update("UPDATE member_user SET mobile=? WHERE id=11", MOBILE);
        }

        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var batch = imports.preview(csvUpload(MOBILE, "L3", "25"), null);
            imports.confirm(batch.batchId());
        }

        assertEquals(alreadyRegistered ? 55 : 30, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(alreadyRegistered, claims.hasCompletedRecovery(users.selectById(11L)));
        if (!alreadyRegistered) {
            assertEquals(new YouzanAssetClaimService.Result("RESTORED", 25, 25, "L3"), claims.recover(11L, MOBILE));
        }
        assertEquals(11, scalar("SELECT user_id FROM member_youzan_member_binding WHERE tenant_id=1 AND merchant_id=9"));
        assertTrue(claims.hasCompletedRecovery(users.selectById(11L)));
        assertEquals(new YouzanAssetClaimService.Result("ALREADY_RESTORED", 0, 25, "L3"), claims.recover(11L, MOBILE));
        assertEquals(55, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(140, scalar("SELECT point FROM member_user WHERE id=12"));
        assertEquals(12, scalar("SELECT claimed_user_id FROM member_youzan_point_snapshot WHERE merchant_id=9"));
        assertEquals(11, scalar("SELECT claimed_user_id FROM member_youzan_point_snapshot WHERE merchant_id IS NULL"));
    }

    @Test void verifiedMobilePaysOnceOnlyAfterCommitAndWhileStillBound() {
        var transaction = new TransactionTemplate(transactions);
        var verified = new MemberMobileVerified(11L, MOBILE);
        transaction.executeWithoutResult(status -> events.publishEvent(verified));
        assertEquals(0, scalar("SELECT restore_status FROM member_youzan_point_snapshot"));
        jdbc.update("UPDATE member_user SET mobile=? WHERE id=11", MOBILE);
        transaction.executeWithoutResult(status -> {
            events.publishEvent(verified);
            status.setRollbackOnly();
        });
        assertEquals(0, scalar("SELECT restore_status FROM member_youzan_point_snapshot"));
        transaction.executeWithoutResult(status -> events.publishEvent(verified));
        assertTrue(claims.hasCompletedRecovery(users.selectById(11L)));
        transaction.executeWithoutResult(status -> events.publishEvent(verified));
        assertPaid();
    }

    @Test void staleBindingCannotHideVerifiedOwnersReceipt() {
        claims.recover(11L, MOBILE);
        jdbc.update("UPDATE member_youzan_member_binding SET user_id=12");
        assertEquals("ALREADY_RESTORED", claims.recover(11L, MOBILE).status());
        assertTrue(claims.hasCompletedRecovery(users.selectById(11L)));
        assertPaid();
    }

    @Test void disabledMemberReceivesPendingImportOnlyAfterReactivation() throws Exception {
        jdbc.update("DELETE FROM member_youzan_point_snapshot");
        jdbc.update("UPDATE member_user SET mobile=?, status=1 WHERE id=11", MOBILE);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            imports.confirm(imports.preview(csvUpload(MOBILE, "L3", "100"), null).batchId());
        }
        assertEquals(0, scalar("SELECT restore_status FROM member_youzan_point_snapshot"));
        assertEquals(30, scalar("SELECT point FROM member_user WHERE id=11"));
        jdbc.update("UPDATE member_user SET status=0 WHERE id=11");
        assertEquals(100, claims.recover(11L, MOBILE).addedPoint());
    }

    @Test void importKeepsSnapshotWhenNoMemberHasImportedPhone() throws Exception {
        claims.recover(11L, MOBILE);
        jdbc.update("UPDATE member_user SET mobile='13800000099' WHERE id=11");

        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var batch = imports.preview(csvUpload(MOBILE, "L3", "100"), null);
            var result = imports.confirm(batch.batchId());
            assertEquals(1, result.importedRows());
            assertEquals("未匹配到会员，已保存待验证资产", result.rows().get(0).outcome());
        }

        assertEquals(130, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(0, scalar("SELECT restore_status FROM member_youzan_point_snapshot WHERE merchant_id IS NULL"));
    }

    @Test void equivalentDirectAndHistoricalRowsPayOnlyOnceEvenAfterTheSourceChanges() {
        addDirectCopy();
        assertEquals(new YouzanAssetClaimService.Result("RESTORED", 100, 100, "L3"), claims.recover(11L, MOBILE));
        jdbc.update("UPDATE member_youzan_point_snapshot SET merchant_id=8, deleted=1 WHERE merchant_id=9");
        assertEquals("ALREADY_RESTORED", claims.recover(11L, MOBILE).status());
        assertEquals(130, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM member_point_record"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void onlyLegacyCopiesAcrossBatchesAreDeduplicated(boolean legacy) {
        addDirectCopy();
        jdbc.update("UPDATE member_youzan_point_snapshot SET batch_id=batch_id+1 WHERE merchant_id IS NULL");
        if (legacy) {
            String legacyHash = YouzanCustomerImportRules.keyedHash("[\"13800000001\",100,7,\"L3\",103]", "synthetic-key-01");
            jdbc.update("UPDATE member_youzan_point_snapshot SET growth_value=7, free_level='L3', snapshot_hash=?", legacyHash);
        }
        int expected = legacy ? 100 : 200;
        assertEquals(expected, claims.recover(11L, MOBILE).addedPoint());
        assertEquals(0, claims.recover(11L, MOBILE).addedPoint());
        assertEquals(30 + expected, scalar("SELECT point FROM member_user WHERE id=11"));
    }

    @Test void repeatedSourceCopiesDoNotDoubleCredit() {
        addDirectCopy();
        assertEquals("RESTORED", claims.recover(11L, MOBILE).status());
        assertEquals("ALREADY_RESTORED", claims.recover(11L, MOBILE).status());
        assertEquals(130, scalar("SELECT point FROM member_user WHERE id=11"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM member_point_record"));
    }

    @Test void otherMembersArchivedReceiptOutsideSourceIsInvisible() {
        claims.recover(11L, MOBILE);
        jdbc.update("UPDATE member_youzan_point_snapshot SET merchant_id=8 WHERE merchant_id=9");
        secondAccount();
        assertEquals("NOT_FOUND", claims.recover(12L, MOBILE).status());
        assertEquals("ALREADY_RESTORED", claims.recover(11L, MOBILE).status());
        assertEquals(1, scalar("SELECT COUNT(*) FROM member_point_record"));
    }

    @Test void deniedAndWrongSourceCannotBindOrPay() {
        var request = new AppMemberUserUpdateMobileByWeixinReqVO(); request.setCode("refused");
        when(weixin.verifiedMobile("refused")).thenThrow(new IllegalStateException("synthetic refusal"));
        assertThrows(RuntimeException.class,()->endpoint.recover(request));
        TenantContextHolder.setTenantId(2L);
        assertThrows(RuntimeException.class,()->claims.recover(11L,MOBILE));
        TenantContextHolder.setTenantId(1L);
        jdbc.update("update member_youzan_point_snapshot set merchant_id=8");
        assertEquals("NOT_FOUND",claims.recover(11L,MOBILE).status());
        jdbc.update("update member_youzan_point_snapshot set merchant_id=9, encrypted_mobile='invalid'");
        assertThrows(RuntimeException.class,()->claims.recover(11L,MOBILE));
        assertEquals("",jdbc.queryForObject("select mobile from member_user where id=11",String.class));
        assertEquals(0,scalar("select count(*) from member_point_record"));
    }
}
