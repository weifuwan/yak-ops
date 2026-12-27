package io.yak.ops.dataservice.config;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

@Configuration
@ComponentScan(basePackages = "io.yak.ops.dataservice",
        excludeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                pattern = "io\\.yak\\.ops\\.dataservice\\.server\\..*"))
public class DataServiceCoreConfiguration {
}
