package com.chaeyeongmin.payment_sim.payment.application.cancel.service.impl;

import com.chaeyeongmin.payment_sim.common.api.ResultCode;
import com.chaeyeongmin.payment_sim.common.exception.BusinessException;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentAttemptRepository;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentCancelRepository;
import com.chaeyeongmin.payment_sim.infra.repository.dto.CancelResultUpdateParam;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelRequest;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelRequestValidator;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelResponse;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelResultStatus;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelValidationError;
import com.chaeyeongmin.payment_sim.payment.application.cancel.service.PaymentCancelService;
import com.chaeyeongmin.payment_sim.payment.application.cancel.support.CancelEventRecorder;
import com.chaeyeongmin.payment_sim.payment.application.cancel.support.CancelReservationHandler;
import com.chaeyeongmin.payment_sim.payment.application.cancel.support.CancelResponseFactory;
import com.chaeyeongmin.payment_sim.payment.application.cancel.transaction.CancelFinalizeTxService;
import com.chaeyeongmin.payment_sim.payment.application.cancel.transaction.CancelPrepareTxService;
import com.chaeyeongmin.payment_sim.payment.application.cancel.transaction.model.CancelPrepareResult;
import com.chaeyeongmin.payment_sim.payment.domain.approval.PaymentAttempt;
import com.chaeyeongmin.payment_sim.payment.domain.approval.PaymentFinalStatus;
import com.chaeyeongmin.payment_sim.payment.domain.cancel.CancelCardVerificationPolicy;
import com.chaeyeongmin.payment_sim.payment.domain.cancel.CancelStatus;
import com.chaeyeongmin.payment_sim.payment.domain.cancel.PaymentCancel;
import com.chaeyeongmin.payment_sim.payment.domain.card.CardFingerprintPolicy;
import com.chaeyeongmin.payment_sim.payment.domain.event.PaymentEventType;
import com.chaeyeongmin.payment_sim.van.client.assembler.VanCancelAssembler;
import com.chaeyeongmin.payment_sim.van.client.dto.VanCancelRequest;
import com.chaeyeongmin.payment_sim.van.client.dto.VanCancelResponse;
import com.chaeyeongmin.payment_sim.van.gateway.VanGateway;
import com.chaeyeongmin.payment_sim.van.gateway.exception.VanGatewayRequestNotSentException;
import com.chaeyeongmin.payment_sim.van.gateway.exception.VanGatewayTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentCancelServiceImplTest {

    private static final CardFingerprintPolicy CARD_FINGERPRINT_POLICY =
            new CardFingerprintPolicy("card-fingerprint-test-secret-key");
    private static final CancelCardVerificationPolicy CANCEL_CARD_VERIFICATION_POLICY =
            new CancelCardVerificationPolicy(CARD_FINGERPRINT_POLICY);

    private PaymentCancelService service;
    private CancelPrepareTxService prepareTransactionService;
    private CancelFinalizeTxService finalizeTransactionService;
    private VanGateway vanGateway;
    private CancelRequestValidator validator;
    private VanCancelAssembler vanCancelAssembler;
    private CancelReservationHandler cancelReservationHandler;
    private CancelEventRecorder recorder;

    private CancelRequest baseReq;

    @BeforeEach
    void setUp() {
        prepareTransactionService = mock(CancelPrepareTxService.class);
        finalizeTransactionService = mock(CancelFinalizeTxService.class);
        vanGateway = mock(VanGateway.class);
        validator = mock(CancelRequestValidator.class);
        vanCancelAssembler = mock(VanCancelAssembler.class);
        recorder = mock(CancelEventRecorder.class);

        service = new PaymentCancelServiceImpl(
                prepareTransactionService,
                finalizeTransactionService,
                vanGateway,
                validator,
                vanCancelAssembler,
                recorder
        );

        baseReq = new CancelRequest(
                "2376-20260519-9991-2001-01",
                "2376-20260519-9991-1001-01",
                1,
                "4242424242424242"
        );
    }

    /**
     * [UT_ID] UT-PAYMENT-CANCEL-001
     * <p>
     * [시나리오]
     * - Given: validator.validate()가 INVALID 계열 예외를 던진다
     * - When : service.cancel() 호출
     * - Then : 예외가 그대로 전파된다
     * - And  : C2에서 종료되므로 TX1 / VAN / TX2 호출이 없어야 한다
     * <p>
     * [흐름도]
     * C1 -> C2(FAIL) 종료
     */
    @Test
    @DisplayName("취소 요청 검증에 실패하면 예외를 전파하고 TX1과 VAN을 호출하지 않는다")
    void cancel_C2_invalid_shouldThrow_andNoCalls() {
        doThrow(new BusinessException(
                ResultCode.INVALID,
                CancelValidationError.INVALID_REQUEST.code()
        ))
                .when(validator)
                .validate(baseReq);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.cancel(baseReq)
        );

        assertEquals(ResultCode.INVALID, exception.getResultCode());
        assertEquals(CancelValidationError.INVALID_REQUEST.code(), exception.getMessage());

        verify(validator).validate(baseReq);
        verifyNoInteractions(prepareTransactionService, finalizeTransactionService, vanGateway, vanCancelAssembler, recorder);
    }

    @Test
    @DisplayName("TX1에서 완료 응답이 결정되면 VAN과 TX2를 호출하지 않고 그대로 반환한다")
    void cancel_prepareCompleted_shouldReturnResponse_withoutVanAndFinalize() {
        CancelResponse completedResponse = CancelResponse.retryLater(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq()
        );
        when(prepareTransactionService.prepare(baseReq))
                .thenReturn(CancelPrepareResult.completed(completedResponse));

        CancelResponse response = service.cancel(baseReq);

        assertSame(completedResponse, response);
        assertEquals(CancelResultStatus.RETRY_LATER, response.cancelStatus());

        verify(validator).validate(baseReq);
        verify(prepareTransactionService).prepare(baseReq);
        verify(finalizeTransactionService, never()).applyVanResult(any(), any());
        verifyNoInteractions(vanGateway, vanCancelAssembler, recorder);
    }

    @Test
    @DisplayName("신규 취소 준비가 끝나면 VAN을 호출하고 TX2에서 최종 응답을 확정한다")
    void cancel_prepareCreated_shouldCallVanAndFinalize() {
        PaymentAttempt originalAttempt = originalApprovedAttempt();
        CancelPrepareResult prepared = CancelPrepareResult.created(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq(),
                originalAttempt
        );
        VanCancelRequest vanRequest = vanCancelRequest();
        VanCancelResponse vanResponse = vanCancelResCancelled();
        CancelResponse finalizedResponse = CancelResponse.cancelled(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq(),
                "VAN-CANCEL-APPROVAL-0001"
        );

        when(prepareTransactionService.prepare(baseReq)).thenReturn(prepared);
        when(vanCancelAssembler.assemble(
                prepared.posTrx(),
                prepared.originalPosTrx(),
                prepared.originalAttemptSeq(),
                prepared.originalAttempt()
        )).thenReturn(vanRequest);
        when(vanGateway.cancel(vanRequest)).thenReturn(vanResponse);
        when(finalizeTransactionService.applyVanResult(prepared, vanResponse)).thenReturn(finalizedResponse);

        CancelResponse response = service.cancel(baseReq);

        assertSame(finalizedResponse, response);
        assertEquals(CancelResultStatus.CANCELLED, response.cancelStatus());
        assertEquals("VAN-CANCEL-APPROVAL-0001", response.cancelApprovalNo());

        verify(validator).validate(baseReq);
        verify(prepareTransactionService).prepare(baseReq);
        verify(vanCancelAssembler).assemble(
                prepared.posTrx(),
                prepared.originalPosTrx(),
                prepared.originalAttemptSeq(),
                prepared.originalAttempt()
        );
        verify(recorder).recordCancelEvent(
                eq(PaymentEventType.CANCEL_VAN_REQUESTED),
                eq(baseReq.posTrx()),
                eq(baseReq.originalPosTrx()),
                eq(baseReq.originalAttemptSeq()),
                isNull(),
                eq(CancelStatus.PENDING.name()),
                isNull(),
                isNull(),
                isNull(),
                eq("VAN cancel requested")
        );
        verify(vanGateway).cancel(vanRequest);
        verify(recorder).recordCancelEvent(
                eq(PaymentEventType.CANCEL_VAN_RESULT_RECEIVED),
                eq(baseReq.posTrx()),
                eq(baseReq.originalPosTrx()),
                eq(baseReq.originalAttemptSeq()),
                eq(ResultCode.OK.name()),
                eq(CancelStatus.CANCELLED.name()),
                eq(vanResponse.vanTrxId()),
                eq(vanResponse.cancelApprovalNo()),
                isNull(),
                eq("VAN cancel result received")
        );
        verify(finalizeTransactionService).applyVanResult(prepared, vanResponse);
    }

    @Test
    @DisplayName("VAN 취소 요청이 전송되지 않으면 PENDING cleanup 후 RETRY_LATER를 반환한다")
    void cancel_vanRequestNotSent_shouldCleanupAndReturnRetryLater() {
        PaymentAttempt originalAttempt = originalApprovedAttempt();
        CancelPrepareResult prepared = CancelPrepareResult.created(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq(),
                originalAttempt
        );
        VanCancelRequest vanRequest = vanCancelRequest();
        CancelResponse retryLaterResponse = CancelResponse.retryLater(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq()
        );

        when(prepareTransactionService.prepare(baseReq)).thenReturn(prepared);
        when(vanCancelAssembler.assemble(
                prepared.posTrx(),
                prepared.originalPosTrx(),
                prepared.originalAttemptSeq(),
                prepared.originalAttempt()
        )).thenReturn(vanRequest);
        doThrow(new VanGatewayRequestNotSentException(new RuntimeException("connect failed")))
                .when(vanGateway)
                .cancel(vanRequest);
        when(prepareTransactionService.cleanupRequestNotSent(prepared)).thenReturn(retryLaterResponse);

        CancelResponse response = service.cancel(baseReq);

        assertSame(retryLaterResponse, response);
        assertEquals(CancelResultStatus.RETRY_LATER, response.cancelStatus());
        verify(prepareTransactionService).cleanupRequestNotSent(prepared);
        verify(finalizeTransactionService, never()).markUnknownTimeout(any());
        verify(finalizeTransactionService, never()).applyVanResult(any(), any());
    }

    @Test
    @DisplayName("VAN 취소 호출이 timeout이면 UNKNOWN_TIMEOUT 확정 TX를 호출하고 RETRY_LATER를 반환한다")
    void cancel_vanTimeout_shouldFinalizeUnknownTimeoutAndReturnRetryLater() {
        PaymentCancelRepository cancelRepository = mock(PaymentCancelRepository.class);
        PaymentAttemptRepository attemptRepository = mock(PaymentAttemptRepository.class);
        CancelPrepareTxService realPrepareTransactionService = new CancelPrepareTxService(
                cancelRepository,
                attemptRepository,
                CANCEL_CARD_VERIFICATION_POLICY,
                cancelReservationHandler =
                        new CancelReservationHandler(
                                cancelRepository,
                                new CancelResponseFactory(),
                                recorder
                        ),
                recorder
        );
        CancelFinalizeTxService realFinalizeTransactionService = new CancelFinalizeTxService(
                cancelRepository,
                new CancelResponseFactory(),
                recorder
        );
        PaymentCancelService serviceUnderTest = new PaymentCancelServiceImpl(
                realPrepareTransactionService,
                realFinalizeTransactionService,
                vanGateway,
                validator,
                vanCancelAssembler,
                recorder
        );
        VanCancelRequest vanRequest = vanCancelRequest();

        when(attemptRepository.acquireExistingPosTrxLock(baseReq.originalPosTrx()))
                .thenReturn(Optional.of(0));
        when(attemptRepository.findByPosTrxAndAttemptSeq(baseReq.originalPosTrx(), baseReq.originalAttemptSeq()))
                .thenReturn(Optional.of(originalApprovedAttempt()));
        when(cancelRepository.findByOriginalPosTrxAndOriginalAttemptSeq(baseReq.originalPosTrx(), baseReq.originalAttemptSeq()))
                .thenReturn(Optional.empty());
        when(cancelRepository.insertPendingCancel(any()))
                .thenReturn(Optional.of(pendingCancel()));
        when(vanCancelAssembler.assemble(
                eq(baseReq.posTrx()),
                eq(baseReq.originalPosTrx()),
                eq(baseReq.originalAttemptSeq()),
                any(PaymentAttempt.class)
        )).thenReturn(vanRequest);
        when(vanGateway.cancel(vanRequest)).thenThrow(
                new VanGatewayTimeoutException(new RuntimeException("timeout"))
        );
        when(cancelRepository.updateCancelResult(any()))
                .thenReturn(Optional.of(unknownTimeoutCancel()));

        CancelResponse response = serviceUnderTest.cancel(baseReq);

        assertEquals(CancelResultStatus.RETRY_LATER, response.cancelStatus());
        verify(vanGateway).cancel(vanRequest);
        ArgumentCaptor<CancelResultUpdateParam> captor =
                ArgumentCaptor.forClass(CancelResultUpdateParam.class);
        verify(cancelRepository).updateCancelResult(captor.capture());
        assertEquals(CancelStatus.UNKNOWN_TIMEOUT, captor.getValue().cancelStatus());
        assertEquals("TIMEOUT", captor.getValue().declineCode());
        verify(recorder, never()).recordCancelEvent(
                eq(PaymentEventType.CANCEL_VAN_RESULT_RECEIVED),
                anyString(),
                anyString(),
                anyInt(),
                any(),
                any(),
                any(),
                any(),
                any(),
                anyString()
        );
    }

    @Test
    @DisplayName("기존 UNKNOWN_TIMEOUT 취소 row가 있으면 VAN 취소를 재호출하지 않고 RETRY_LATER를 반환한다")
    void cancel_existingUnknownTimeout_shouldReturnRetryLaterWithoutVanCall() {
        PaymentCancelRepository cancelRepository = mock(PaymentCancelRepository.class);
        PaymentAttemptRepository attemptRepository = mock(PaymentAttemptRepository.class);
        CancelPrepareTxService realPrepareTransactionService = new CancelPrepareTxService(
                cancelRepository,
                attemptRepository,
                CANCEL_CARD_VERIFICATION_POLICY,
                new CancelReservationHandler(
                        cancelRepository,
                        new CancelResponseFactory(),
                        recorder
                ),
                recorder
        );

        CancelFinalizeTxService realFinalizeTransactionService = new CancelFinalizeTxService(
                cancelRepository,
                new CancelResponseFactory(),
                recorder
        );
        PaymentCancelService serviceUnderTest = new PaymentCancelServiceImpl(
                realPrepareTransactionService,
                realFinalizeTransactionService,
                vanGateway,
                validator,
                vanCancelAssembler,
                recorder
        );

        when(attemptRepository.acquireExistingPosTrxLock(baseReq.originalPosTrx()))
                .thenReturn(Optional.of(0));
        when(attemptRepository.findByPosTrxAndAttemptSeq(baseReq.originalPosTrx(), baseReq.originalAttemptSeq()))
                .thenReturn(Optional.of(originalApprovedAttempt()));
        when(cancelRepository.findByOriginalPosTrxAndOriginalAttemptSeq(baseReq.originalPosTrx(), baseReq.originalAttemptSeq()))
                .thenReturn(Optional.of(unknownTimeoutCancel()));

        CancelResponse response = serviceUnderTest.cancel(baseReq);

        assertEquals(CancelResultStatus.RETRY_LATER, response.cancelStatus());
        verify(vanGateway, never()).cancel(any(VanCancelRequest.class));
        verify(vanCancelAssembler, never()).assemble(anyString(), anyString(), anyInt(), any(PaymentAttempt.class));
        verify(cancelRepository, never()).insertPendingCancel(any());
        verify(cancelRepository, never()).updateCancelResult(any());
    }

    private PaymentAttempt originalApprovedAttempt() {
        return new PaymentAttempt(
                PaymentFinalStatus.APPROVED.name(),
                "A207076083",
                null,
                "42424242",
                "4242",
                "VISA",
                CARD_FINGERPRINT_POLICY.generate("4242424242424242"),
                1,
                10000,
                "2376-20260519-9991-1001-01"
        );
    }

    private PaymentCancel unknownTimeoutCancel() {
        return new PaymentCancel(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq(),
                CancelStatus.UNKNOWN_TIMEOUT,
                null,
                null,
                "TIMEOUT"
        );
    }

    private PaymentCancel pendingCancel() {
        return new PaymentCancel(
                baseReq.posTrx(),
                baseReq.originalPosTrx(),
                baseReq.originalAttemptSeq(),
                CancelStatus.PENDING,
                null,
                null,
                null
        );
    }

    private VanCancelRequest vanCancelRequest() {
        return VanCancelRequest.builder()
                .posTrx(baseReq.posTrx())
                .originalPosTrx(baseReq.originalPosTrx())
                .originalAttemptSeq(baseReq.originalAttemptSeq())
                .amount(10000)
                .approvalNo("A207076083")
                .vanTrxId("2376-20260519-9991-1001-01")
                .cardLast4("4242")
                .build();
    }

    private VanCancelResponse vanCancelResCancelled() {
        return VanCancelResponse.builder()
                .posTrx(baseReq.posTrx())
                .originalPosTrx(baseReq.originalPosTrx())
                .originalAttemptSeq(baseReq.originalAttemptSeq())
                .cancelStatus(CancelStatus.CANCELLED)
                .cancelApprovalNo("VAN-CANCEL-APPROVAL-0001")
                .declineCode(null)
                .vanTrxId("2376-20260519-9991-1001-01")
                .message("CANCELLED_BY_VAN")
                .respondedAt(LocalDateTime.now())
                .build();
    }
}
