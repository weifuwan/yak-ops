package io.yak.ops.scheduler.quartz;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.yak.ops.scheduler.api.SchedulerApi;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;

class QuartzSchedulerAutoConfigurationTest {

    @Test
    void shouldSkipSchedulerApiWhenSchedulerBeanIsMissing() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(QuartzSchedulerAutoConfiguration.class);
            context.refresh();

            assertEquals(0, context.getBeanNamesForType(SchedulerApi.class).length);
        }
    }

    @Test
    void shouldCreateSchedulerApiWhenQuartzFactoryBeanIsAvailable() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(SchedulerFactoryBean.class, () -> {
                SchedulerFactoryBean factoryBean = new SchedulerFactoryBean();
                factoryBean.setAutoStartup(false);
                return factoryBean;
            });
            context.register(QuartzSchedulerAutoConfiguration.class);
            context.refresh();

            assertNotNull(context.getBean(SchedulerApi.class));
        }
    }
}
