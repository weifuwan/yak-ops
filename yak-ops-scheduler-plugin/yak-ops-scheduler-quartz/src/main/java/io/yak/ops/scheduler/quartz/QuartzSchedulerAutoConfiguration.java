package io.yak.ops.scheduler.quartz;

import io.yak.ops.scheduler.api.SchedulerApi;

import org.quartz.Scheduler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.quartz.QuartzAutoConfiguration;
import org.springframework.context.annotation.Bean;

// The schema initializer excludes QuartzAutoConfiguration, so only expose the adapter
// when the application context actually contains a Quartz Scheduler.
@AutoConfiguration(after = {QuartzAutoConfiguration.class})
@ConditionalOnClass(value = Scheduler.class)
@ConditionalOnBean(Scheduler.class)
public class QuartzSchedulerAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SchedulerApi schedulerApi(Scheduler scheduler) {
        return new QuartzScheduler(scheduler);
    }
}
