package com.chaeyeongmin.payment_sim.recovery.application.batch;

import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import org.springframework.batch.core.*;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(PostgresTestContainer.class)
@TestPropertySource(properties = {
        "spring.batch.jdbc.initialize-schema=always",
        "payment.card.secret-key=postgres-testcontainers-card-secret-key"
})
class RecoveryBatchJobSmokeTest {

    @Autowired
    private JobLauncher jobLauncher;

    @Autowired
    @Qualifier("recoveryJob")
    private Job recoveryJob;

    @Test
    void recoveryJob_completes() throws Exception {
        JobParameters params = new JobParametersBuilder()
                .addLong("run.id", System.currentTimeMillis())
                .toJobParameters();

        JobExecution execution = jobLauncher.run(recoveryJob, params);

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        var stepExecutions = execution.getStepExecutions();

        // step이 2개인지 확인
        assertThat(stepExecutions).isNotNull().hasSize(2);

        // discoverAndRegisterRecoveryTasksStep 찾기
        // status == COMPLETED 확인
        var discoverStep = execution.getStepExecutions().stream()
                .filter(step -> step.getStepName().equals("discoverAndRegisterRecoveryTasksStep"))
                .findFirst();

        assertThat(discoverStep).isPresent();
        var discoveredStep = discoverStep.get();
        assertThat(discoveredStep.getStatus()).isEqualTo(BatchStatus.COMPLETED);

        // processRecoveryTasksStep 찾기
        // status == COMPLETED 확인
        var processStep = execution.getStepExecutions().stream()
                .filter(step -> step.getStepName().equals("processRecoveryTasksStep"))
                .findFirst();

        assertThat(processStep).isPresent();
        var processedStep = processStep.get();
        assertThat(processedStep.getStatus()).isEqualTo(BatchStatus.COMPLETED);

    }

}
