package io.yak.ops.scheduler.quartz;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Proxy;

import io.yak.ops.scheduler.api.SchedulerApi;

import org.junit.jupiter.api.Test;
import org.quartz.Scheduler;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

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
    void shouldCreateSchedulerApiWhenSchedulerBeanIsAvailable() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(Scheduler.class, QuartzSchedulerAutoConfigurationTest::schedulerStub);
            context.register(QuartzSchedulerAutoConfiguration.class);
            context.refresh();

            assertNotNull(context.getBean(SchedulerApi.class));
        }
    }

    private static Scheduler schedulerStub() {
        return (Scheduler) Proxy.newProxyInstance(
                Scheduler.class.getClassLoader(),
                new Class<?>[] {Scheduler.class},
                (proxy, method, args) -> {
                    if ("toString".equals(method.getName())) {
                        return "scheduler-stub";
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    return null;
                });
    }
}
