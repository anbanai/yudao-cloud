package cn.iocoder.yudao.module.trade.framework.order.config;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 交易订单的配置项
 *
 * @author LeeYan9
 * @since 2022-09-15
 */
@ConfigurationProperties(prefix = "yudao.trade.order")
@Data
@Validated
public class TradeOrderProperties {

    private static final String PAY_APP_KEY_DEFAULT = "mall";

    /**
     * 支付应用标识
     *
     * 在 pay 模块的 [支付管理 -> 应用信息] 里添加
     */
    @NotEmpty(message = "Pay 应用标识不能为空")
    private String payAppKey = PAY_APP_KEY_DEFAULT;

    /**
     * 支付超时时间
     */
    @NotNull(message = "支付超时时间不能为空")
    private Duration payExpireTime;

    public LocalDateTime calculatePayExpireTime(LocalDateTime createTime) {
        return createTime.plus(payExpireTime);
    }

    /**
     * 收货超时时间
     */
    @NotNull(message = "收货超时时间不能为空")
    private Duration receiveExpireTime;

    /**
     * 评论超时时间
     */
    @NotNull(message = "评论超时时间不能为空")
    private Duration commentExpireTime;

    /**
     * 是否同步订单状态到微信小程序
     */
    @NotNull(message = "是否同步订单状态到微信小程序不能为空")
    private Boolean statusSyncToWxaEnable;

    /** 允许上报易宝发货的租户及其已配置的会员小程序 AppID。默认空。 */
    private Map<Long, String> yeepayWechatShippingAppIds = Map.of();

    /** 暂停微信上报，已启用租户仍登记真实发货记录。 */
    private boolean yeepayWechatShippingPaused;

}
