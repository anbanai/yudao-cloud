package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.config.MemberConfigApi;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.product.api.comment.ProductCommentApi;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.trade.api.order.TradeOrderApiImpl;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderLogMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderReshipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradePurchaseLockMapper;
import cn.iocoder.yudao.module.trade.dal.redis.no.TradeNoRedisDAO;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClientFactory;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.cart.CartService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryPickUpStoreService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsLabelNormalizer;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillServiceImpl;
import cn.iocoder.yudao.module.trade.service.logistics.SfLabelTemplateResolver;
import cn.iocoder.yudao.module.trade.service.logistics.TradeMerchantLogisticsConfigService;
import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeCombinationOrderHandler;
import cn.iocoder.yudao.module.trade.service.price.TradePriceService;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class TradeOrderServiceStartupTest {

    @Test
    void initializesOrderApiAndWaybillServiceWithFinalOrderUpdateProxy() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getDefaultListableBeanFactory().setAllowCircularReferences(true);
            context.register(TradeOrderApiImpl.class, TradeOrderUpdateServiceImpl.class,
                    TradeCombinationOrderHandler.class, TradeOrderQueryServiceImpl.class,
                    TradeOrderReshipmentService.class, LogisticsWaybillServiceImpl.class, AopConfiguration.class);
            for (Class<?> type : List.of(TradeOrderMapper.class, TradeOrderReshipmentMapper.class,
                    TradeOrderLogMapper.class, ProductMerchantApi.class, TradeOrderItemMapper.class, TradeOrderSubMapper.class,
                    TradePurchaseLockMapper.class, TradeNoRedisDAO.class, MemberConfigApi.class,
                    TradeWechatShippingService.class, CartService.class, TradePriceService.class,
                    DeliveryExpressService.class, TradeMessageService.class, DeliveryPickUpStoreService.class,
                    PayOrderApi.class, MemberAddressApi.class, MemberLevelApi.class, ProductCommentApi.class, SocialClientApi.class,
                    PayRefundApi.class, CombinationRecordApi.class, TradeOrderProperties.class,
                    ExpressClientFactory.class, MemberUserApi.class, TradeLogisticsWaybillMapper.class,
                    TradeLogisticsAccountMapper.class, MerchantShippingCardMapper.class, TradeMerchantLogisticsConfigService.class,
                    TradeWechatLogisticsWaybillMapper.class, TradeLogisticsPrintDeviceMapper.class,
                    MerchantShippingCardService.class,
                    TradeLogisticsPrintTaskMapper.class, TradeLogisticsTraceMapper.class, SfLogisticsClient.class,
                    SfLabelTemplateResolver.class, LogisticsLabelNormalizer.class, FileApi.class, ProductSkuApi.class,
                    PlatformTransactionManager.class)) {
                context.getBeanFactory().registerSingleton(type.getName(), mock(type));
            }
            context.refresh();

            assertThat(AopUtils.isAopProxy(context.getBean(TradeOrderReshipmentService.class))).isTrue();
            TradeOrderUpdateService updateService = context.getBean(TradeOrderUpdateService.class);
            assertThat(AopUtils.isAopProxy(updateService)).isTrue();
            assertThat(ReflectionTestUtils.getField(context.getBean(LogisticsWaybillService.class), "orderUpdateService"))
                    .isSameAs(updateService);
            assertThat(ReflectionTestUtils.getField(context.getBean(TradeOrderApiImpl.class), "tradeOrderUpdateService"))
                    .isSameAs(updateService);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAsync
    @EnableTransactionManagement(proxyTargetClass = true)
    static class AopConfiguration {
    }
}
