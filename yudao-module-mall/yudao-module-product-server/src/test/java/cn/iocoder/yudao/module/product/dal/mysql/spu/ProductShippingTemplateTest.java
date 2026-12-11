package cn.iocoder.yudao.module.product.dal.mysql.spu;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductShippingTemplateTest {

    private JdbcTemplate db;
    private DataSourceTransactionManager transactions;

    @BeforeEach
    void setUp() {
        var dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=150", "sa", "");
        db = new JdbcTemplate(dataSource);
        transactions = new DataSourceTransactionManager(dataSource);
        db.execute("CREATE TABLE trade_delivery_express_template("
                + "id BIGINT,tenant_id BIGINT,merchant_id BIGINT,deleted INT,charge_mode INT,billing_card_id BIGINT)");
        db.execute("CREATE TABLE trade_merchant_shipping_card("
                + "id BIGINT,tenant_id BIGINT,merchant_id BIGINT,deleted INT,status VARCHAR(16), default_device_id BIGINT DEFAULT 1"
                    + ", monthly_card VARCHAR(64) DEFAULT 'test', sender_name VARCHAR(64) DEFAULT 'test'"
                    + ", sender_phone VARCHAR(64) DEFAULT 'test', sender_province VARCHAR(64) DEFAULT 'test'"
                    + ", sender_city VARCHAR(64) DEFAULT 'test', sender_district VARCHAR(64) DEFAULT 'test'"
                    + ", sender_address VARCHAR(64) DEFAULT 'test')");
        db.update("INSERT INTO trade_merchant_shipping_card (id,tenant_id,merchant_id,deleted,status) VALUES"
                + "(1,10,20,0,'VERIFIED'),(2,10,20,0,'PENDING'),(3,10,20,1,'VERIFIED'),"
                + "(4,10,21,0,'VERIFIED'),(5,11,20,0,'VERIFIED')");
        db.update("INSERT INTO trade_delivery_express_template VALUES"
                + "(101,10,20,0,1,1),(102,10,20,0,1,2),(103,10,20,0,1,3),"
                + "(104,10,20,0,1,4),(105,11,20,0,1,5),(106,10,21,0,1,4),"
                + "(107,10,20,1,1,1),(108,10,20,0,9,1),(109,10,20,0,1,NULL)");
    }

    @Test
    void summaryShowsOnlyTheLinkedTenantsDisplayFieldsEvenAfterDeletion() {
        db.execute("ALTER TABLE trade_delivery_express_template ADD name VARCHAR(64)");
        db.execute("ALTER TABLE trade_delivery_express_template ADD sender_city VARCHAR(64)");
        db.update("UPDATE trade_delivery_express_template SET name='江浙快递',sender_city='杭州' WHERE id=107");
        var summary = ProductShippingTemplate.getSummary(db, 10L, 107L);
        org.assertj.core.api.Assertions.assertThat(summary)
                .extracting("id", "name", "senderCity", "chargeMode").containsExactly(107L, "江浙快递", "杭州", 1);
        org.assertj.core.api.Assertions.assertThat(ProductShippingTemplate.getSummary(db, 11L, 107L)).isNull();
    }

    @Test
    void canAssign_requiresActiveTemplateOwnedByMerchantAndTenantWithoutRequiringVerification() {
        assertTrue(ProductShippingTemplate.canAssign(db, 10L, 20L, 101L));
        assertTrue(ProductShippingTemplate.canAssign(db, 10L, 20L, 102L));
        for (long templateId : new long[]{103, 104, 105, 106, 107, 108, 109}) {
            assertFalse(ProductShippingTemplate.canAssign(db, 10L, 20L, templateId), "template " + templateId);
        }
    }

    @Test
    void incompleteSenderCannotBeAssignedEvenWithVerifiedStatus() {
        db.update("UPDATE trade_merchant_shipping_card SET sender_address=' ' WHERE id=1");
        assertFalse(ProductShippingTemplate.canAssign(db, 10L, 20L, 101L));
    }

    @Test
    void productAssignmentHoldsTemplateLockUntilCommit() {
        var productWrite = new TransactionTemplate(transactions);
        var templateDelete = new TransactionTemplate(transactions);
        templateDelete.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Runnable delete = () -> templateDelete.executeWithoutResult(status ->
                db.update("UPDATE trade_delivery_express_template SET deleted=1 WHERE id=101"));
        productWrite.executeWithoutResult(status -> {
            assertTrue(ProductShippingTemplate.canAssign(db, 10L, 20L, 101L));
            assertThrows(QueryTimeoutException.class, delete::run);
        });
        delete.run();
        assertFalse(ProductShippingTemplate.canAssign(db, 10L, 20L, 101L));
    }
}
