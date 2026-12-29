package com.chaeyeongmin.payment_sim.pa1;

import com.chaeyeongmin.payment_sim.recovery.api.RecoveryAdminController;
import com.chaeyeongmin.payment_sim.recovery.application.batch.RecoveryBatchConfig;
import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PA1 공개 테스트: 프로파일 없이도 Recovery 관리 API와 배치 설정이 뜬다.
 */
@SpringBootTest
@Import(PostgresTestContainer.class)
class RecoveryBeansPresentTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void 프로파일_없이_Recovery_관리_API와_배치_설정_빈이_있다() {
        assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();
        assertThat(context.getBeanNamesForType(RecoveryAdminController.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(RecoveryBatchConfig.class)).hasSize(1);
        assertThat(context.containsBean("recoveryJob")).isTrue();
    }
}
