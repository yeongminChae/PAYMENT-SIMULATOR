package com.chaeyeongmin.van_sim.pa1;

import com.chaeyeongmin.van_sim.support.PostgresTestcontainersConfig;
import com.chaeyeongmin.van_sim.transaction.api.tcp.approval.ApprovalTcpHandler;
import com.chaeyeongmin.van_sim.transaction.api.tcp.cancel.CancelTcpHandler;
import com.chaeyeongmin.van_sim.transaction.api.tcp.inquiry.InquiryTcpHandler;
import com.chaeyeongmin.van_sim.transaction.api.tcp.reversal.ReversalTcpHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PA1 공개 테스트: VAN Simulator가 프로파일 없이 승인 · 취소 · 망취소 · 조회 핸들러를 가진다.
 */
@SpringBootTest(properties = "van.tcp.port=0")
@Import(PostgresTestcontainersConfig.class)
class VanHandlersPresentTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void 프로파일_없이_TCP_핸들러_4개가_있다() {
        assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();
        assertThat(context.getBeanNamesForType(ApprovalTcpHandler.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(CancelTcpHandler.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(ReversalTcpHandler.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(InquiryTcpHandler.class)).hasSize(1);
    }
}
