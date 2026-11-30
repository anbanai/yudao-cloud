package cn.iocoder.yudao.module.product.service.youzan;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
public class YouzanMigrationSchedulerConfig {
    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler youzanMigrationScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("youzan-migration-");
        return scheduler;
    }
}
