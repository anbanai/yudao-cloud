package cn.iocoder.yudao.framework.web.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "yudao.http-log")
public class HttpLogProperties {

    private boolean enabled;

    private List<String> excludePaths = new ArrayList<>();

}
