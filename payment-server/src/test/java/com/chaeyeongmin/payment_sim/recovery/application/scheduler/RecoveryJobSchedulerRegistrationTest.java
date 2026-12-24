package com.chaeyeongmin.payment_sim.recovery.application.scheduler;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RecoveryJobSchedulerRegistrationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(JobLauncher.class, () -> mock(JobLauncher.class))
            .withBean("recoveryJob", Job.class, () -> mock(Job.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withUserConfiguration(RecoveryJobSchedulerTestConfig.class);

    @Test
    void 프로파일_없이_schedule_enabled가_true이면_scheduler가_등록된다() {
        contextRunner
                .withPropertyValues("payment.recovery.schedule.enabled=true")
                .run(context -> assertThat(context)
                        .hasSingleBean(RecoveryJobScheduler.class));
    }

    @Test
    void 프로파일_없이_schedule_enabled가_false이면_scheduler가_등록되지_않는다() {
        contextRunner
                .withPropertyValues("payment.recovery.schedule.enabled=false")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(RecoveryJobScheduler.class));
    }

    @Configuration(proxyBeanMethods = false)
    @Import(RecoveryJobScheduler.class)
    static class RecoveryJobSchedulerTestConfig {
    }
}
