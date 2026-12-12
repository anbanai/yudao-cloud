package cn.iocoder.yudao.module.trade.dal.mysql.delivery;

import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryExpressTemplateMapperTest {

    @Test
    void productPickerIncludesPendingCardsForTheRequestedMerchantAndTenant() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(DeliveryExpressTemplateMapper.class);
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession();
             var sql = session.getConnection().createStatement()) {
            sql.execute("CREATE TABLE trade_merchant_shipping_card (id BIGINT, tenant_id BIGINT, merchant_id BIGINT,"
                    + " deleted INT, status VARCHAR(16), default_device_id BIGINT DEFAULT 1"
                    + ", monthly_card VARCHAR(64) DEFAULT 'test', sender_name VARCHAR(64) DEFAULT 'test'"
                    + ", sender_phone VARCHAR(64) DEFAULT 'test', sender_province VARCHAR(64) DEFAULT 'test'"
                    + ", sender_city VARCHAR(64) DEFAULT 'test', sender_district VARCHAR(64) DEFAULT 'test'"
                    + ", sender_address VARCHAR(64) DEFAULT 'test')");
            sql.execute("CREATE TABLE trade_delivery_express_template (id BIGINT, tenant_id BIGINT, merchant_id BIGINT,"
                    + " deleted INT, billing_card_id BIGINT, charge_mode INT, sort INT)");
            sql.execute("INSERT INTO trade_merchant_shipping_card (id,tenant_id,merchant_id,deleted,status) VALUES (1,10,20,0,'VERIFIED'),(2,10,20,0,'PENDING'),"
                    + "(3,11,20,0,'VERIFIED'),(4,10,21,0,'VERIFIED'),(5,10,20,1,'VERIFIED')");
            sql.execute("INSERT INTO trade_delivery_express_template VALUES (100,10,20,0,1,1,2),(101,10,20,0,1,2,1),"
                    + "(102,10,20,0,2,1,0),(103,10,20,0,3,1,0),(104,10,20,0,4,1,0),(105,10,20,0,5,1,0),"
                    + "(106,10,20,0,1,9,0),(107,10,20,1,1,1,0),(108,10,21,0,4,1,0),(109,11,20,0,3,1,0)");
            sql.execute("UPDATE trade_merchant_shipping_card SET default_device_id=NULL WHERE id=2");
            var mapper = session.getMapper(DeliveryExpressTemplateMapper.class);
            assertThat(mapper.selectAssignableByMerchant(10L, 20L))
                    .extracting(DeliveryExpressTemplateDO::getId).containsExactly(101L, 100L);
            sql.execute("UPDATE trade_merchant_shipping_card SET default_device_id=1 WHERE id=2");
            session.clearCache();
            assertThat(mapper.selectAssignableByMerchant(10L, 20L))
                    .extracting(DeliveryExpressTemplateDO::getId).containsExactly(102L, 101L, 100L);
            sql.execute("INSERT INTO trade_delivery_express_template VALUES (110,10,20,0,2,1,0),(111,10,NULL,0,NULL,1,0)");
            session.clearCache();
            assertThat(mapper.selectAssignableByMerchant(10L, 20L))
                    .extracting(DeliveryExpressTemplateDO::getId).containsExactly(102L, 110L, 101L, 100L);
        }
    }
}
