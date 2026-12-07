package cn.iocoder.yudao.module.trade.job.order;

import cn.iocoder.yudao.framework.tenant.core.job.TenantJob;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import com.xxl.job.core.handler.annotation.XxlJob;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

@Component
public class TradeWechatShippingJob {

    @Resource
    private TradeWechatShippingService tradeWechatShippingService;

    @XxlJob("tradeWechatShippingJob")
    @TenantJob
    public String execute() {
        return String.format("处理微信发货任务 %s 条", tradeWechatShippingService.processPending());
    }
}
