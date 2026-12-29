package com.chaeyeongmin.payment_sim.payment.api.integration;

import com.chaeyeongmin.payment_sim.infra.repository.PaymentCancelRepository;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentReversalRepository;
import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import com.chaeyeongmin.payment_sim.van.client.dto.VanReversalRequest;
import com.chaeyeongmin.payment_sim.van.client.dto.VanReversalResponse;
import com.chaeyeongmin.payment_sim.van.client.dto.VanReversalResultCode;
import com.chaeyeongmin.payment_sim.van.client.dto.VanReversalStatus;
import com.chaeyeongmin.payment_sim.van.gateway.VanGateway;
import com.chaeyeongmin.payment_sim.van.gateway.impl.TestVanGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 취소 · 망취소 PENDING insert의 unique 충돌(동시 요청 경합)이 PostgreSQL에서도 정상 재요청과 같은 응답을 주는지 확인한다.
 *
 * <p>실제 경합은 재현이 어려우므로, 앞선 중복 확인(원거래 기준 기존 row 조회)을 한 번 비켜 가게 만들어
 * 이미 row가 있는 상태에서 PENDING insert가 실행되게 한다. (PA1-07에서 찾은 500 버그 회귀 테스트)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestContainer.class, TestVanGateway.class})
@TestPropertySource(properties = "payment.van.mode=simulated")
class PendingInsertConflictIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoSpyBean PaymentCancelRepository cancelRepository;
    @MockitoSpyBean PaymentReversalRepository reversalRepository;
    @MockitoSpyBean VanGateway vanGateway;

    @BeforeEach
    void setUp() {
        cleanup();
        // TestVanGateway는 망취소를 지원하지 않으므로 성공 응답으로 대신한다.
        doAnswer(inv -> {
            VanReversalRequest req = inv.getArgument(0);
            return VanReversalResponse.builder()
                    .reversalPosTrx(req.reversalPosTrx())
                    .originalPosTrx(req.originalPosTrx())
                    .originalAttemptSeq(req.originalAttemptSeq())
                    .reversalStatus(VanReversalStatus.REVERSED)
                    .resultCode(VanReversalResultCode.SUCCESS)
                    .reversalApprovalNo("R777000001")
                    .vanReversalTrxId("VAN-REVERSAL-CONFLICT-" + req.reversalPosTrx())
                    .build();
        }).when(vanGateway).reversal(any());
    }

    @AfterEach
    void cleanup() {
        String prefix = "2376-20260601-9978-%";
        jdbcTemplate.update("DELETE FROM PAYMENT_REVERSAL WHERE ORIGINAL_TRX_NO LIKE ?", prefix);
        jdbcTemplate.update("DELETE FROM PAYMENT_CANCEL WHERE ORIGINAL_TRX_NO LIKE ?", prefix);
        jdbcTemplate.update("DELETE FROM PAYMENT_EVENT_LOG WHERE POS_TRX LIKE ? OR ORIGINAL_POS_TRX LIKE ?", prefix, prefix);
        jdbcTemplate.update("DELETE FROM PAYMENT_EXTERNAL_INFO WHERE POS_TRX LIKE ?", prefix);
        jdbcTemplate.update("DELETE FROM PAYMENT_ATTEMPT WHERE POS_TRX LIKE ?", prefix);
        jdbcTemplate.update("DELETE FROM PAYMENT_ATTEMPT_SEQ WHERE POS_TRX LIKE ?", prefix);
    }

    @Test
    void 취소_PENDING_insert가_unique_충돌해도_정상_재취소와_같은_응답을_준다() throws Exception {
        // 기준: 정상 경로 (두 번째 취소가 C4에서 기존 row를 찾음)
        int seqA = approve("2376-20260601-9978-1001-01", "4242424242424242");
        JsonNode firstA = cancel("2376-20260601-9978-2001-01", "2376-20260601-9978-1001-01", seqA);
        JsonNode normalSecond = cancel("2376-20260601-9978-2002-01", "2376-20260601-9978-1001-01", seqA);

        // 충돌 경로: 두 번째 취소가 C4를 비켜 가 insert에서 unique 충돌
        int seqB = approve("2376-20260601-9978-1002-01", "4242424242424242");
        JsonNode firstB = cancel("2376-20260601-9978-2003-01", "2376-20260601-9978-1002-01", seqB);
        forceCancelPrecheckMiss();
        JsonNode conflictSecond = cancel("2376-20260601-9978-2004-01", "2376-20260601-9978-1002-01", seqB);

        assertThat(conflictSecond.path("result_code").asText()).isEqualTo(normalSecond.path("result_code").asText());
        assertThat(conflictSecond.path("data").path("cancelStatus").asText())
                .isEqualTo(normalSecond.path("data").path("cancelStatus").asText());
        assertThat(conflictSecond.path("data").path("cancelApprovalNo").asText())
                .isEqualTo(firstB.path("data").path("cancelApprovalNo").asText());
        assertThat(count("PAYMENT_CANCEL", "2376-20260601-9978-1002-01")).isEqualTo(1);
        assertThat(firstA.path("data").path("cancelStatus").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void 망취소_PENDING_insert가_unique_충돌해도_정상_재요청과_같은_응답을_준다() throws Exception {
        int seqA = approve("2376-20260601-9978-1011-01", "4111111100087777");
        JsonNode firstA = reversal("2376-20260601-9978-3001-01", "2376-20260601-9978-1011-01", seqA);
        JsonNode normalSecond = reversal("2376-20260601-9978-3002-01", "2376-20260601-9978-1011-01", seqA);

        int seqB = approve("2376-20260601-9978-1012-01", "4111111100087777");
        reversal("2376-20260601-9978-3003-01", "2376-20260601-9978-1012-01", seqB);
        forceReversalPrecheckMiss();
        JsonNode conflictSecond = reversal("2376-20260601-9978-3004-01", "2376-20260601-9978-1012-01", seqB);

        assertThat(conflictSecond.path("result_code").asText()).isEqualTo(normalSecond.path("result_code").asText());
        assertThat(conflictSecond.path("data").path("reversalStatus").asText())
                .isEqualTo(normalSecond.path("data").path("reversalStatus").asText());
        assertThat(count("PAYMENT_REVERSAL", "2376-20260601-9978-1012-01")).isEqualTo(1);
        assertThat(firstA.path("result_code").asText()).isNotBlank();
    }

    private void forceCancelPrecheckMiss() {
        AtomicBoolean inserted = new AtomicBoolean(false);
        doAnswer(inv -> inserted.get() ? inv.callRealMethod() : Optional.empty())
                .when(cancelRepository).findByOriginalPosTrxAndOriginalAttemptSeq(anyString(), anyInt());
        doAnswer(inv -> {
            inserted.set(true);
            return inv.callRealMethod();
        }).when(cancelRepository).insertPendingCancel(any());
    }

    private void forceReversalPrecheckMiss() {
        AtomicBoolean inserted = new AtomicBoolean(false);
        doAnswer(inv -> inserted.get() ? inv.callRealMethod() : Optional.empty())
                .when(reversalRepository).findByOriginalPosTrxAndOriginalAttemptSeq(anyString(), anyInt());
        doAnswer(inv -> {
            inserted.set(true);
            return inv.callRealMethod();
        }).when(reversalRepository).insertPendingReversal(any());
    }

    private int approve(String posTrx, String pan) throws Exception {
        String body = """
                {"posTrx":"%s","amount":10000,"card":{"pan":"%s","expiryYyMm":"2812"}}
                """.formatted(posTrx, pan);
        return call("/api/v1/payments/approve", body).path("data").path("attemptSeq").asInt();
    }

    private JsonNode cancel(String posTrx, String originalPosTrx, int seq) throws Exception {
        String body = """
                {"posTrx":"%s","originalPosTrx":"%s","originalAttemptSeq":%d,"cardNo":"4242424242424242"}
                """.formatted(posTrx, originalPosTrx, seq);
        return call("/api/v1/payments/cancel", body);
    }

    private JsonNode reversal(String reversalPosTrx, String originalPosTrx, int seq) throws Exception {
        String body = """
                {"reversalPosTrx":"%s","originalPosTrx":"%s","originalAttemptSeq":%d}
                """.formatted(reversalPosTrx, originalPosTrx, seq);
        return call("/api/v1/payments/reversal", body);
    }

    private JsonNode call(String path, String body) throws Exception {
        String res = mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res);
    }

    private int count(String table, String originalPosTrx) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE ORIGINAL_TRX_NO = ?", Integer.class, originalPosTrx);
    }
}
