package io.yak.ops.tools.datasource;

import io.yak.ops.dao.DaoConfiguration;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.quartz.QuartzAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Import(DaoConfiguration.class)
@Profile("init")
@SpringBootApplication(
        exclude = QuartzAutoConfiguration.class,
        excludeName = "io.yak.ops.plugin.registry.jdbc.JdbcRegistryAutoConfiguration")
public class InitializeYakOps {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(InitializeYakOps.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.run(args);
    }

    @Component
    @Profile("init")
    static class InitializeRunner implements CommandLineRunner {

        private final YakOpsManager yakOpsManager;

        InitializeRunner(YakOpsManager yakOpsManager) {
            this.yakOpsManager = yakOpsManager;
        }

        @Override
        public void run(String... args) throws Exception {
            yakOpsManager.initializeOrValidate();
        }
    }
}
