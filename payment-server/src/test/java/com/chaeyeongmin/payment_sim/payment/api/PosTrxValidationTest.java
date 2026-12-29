package com.chaeyeongmin.payment_sim.payment.api;

import com.chaeyeongmin.payment_sim.common.api.ResultCode;
import com.chaeyeongmin.payment_sim.common.exception.BusinessException;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentAttemptRepository;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentCancelRepository;
import com.chaeyeongmin.payment_sim.payment.api.approval.ApproveRequest;
import com.chaeyeongmin.payment_sim.payment.api.approval.ApproveRequestValidator;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelRequest;
import com.chaeyeongmin.payment_sim.payment.api.cancel.CancelRequestValidator;
import com.chaeyeongmin.payment_sim.payment.api.common.CardInput;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.CancelInquiryRequest;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.CancelInquiryRequestValidator;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.InquiryRequest;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.InquiryRequestValidator;
import com.chaeyeongmin.payment_sim.payment.api.reversal.ReversalRequest;
import com.chaeyeongmin.payment_sim.payment.api.reversal.ReversalRequestValidator;
import com.chaeyeongmin.payment_sim.payment.application.approval.service.impl.PaymentApprovalServiceImpl;
import com.chaeyeongmin.payment_sim.payment.application.approval.support.ApprovalEventRecorder;
import com.chaeyeongmin.payment_sim.payment.application.approval.transaction.ApprovalFinalizeTxService;
import com.chaeyeongmin.payment_sim.payment.application.approval.transaction.ApprovalPrepareTxService;
import com.chaeyeongmin.payment_sim.payment.application.cancel.service.impl.PaymentCancelServiceImpl;
import com.chaeyeongmin.payment_sim.payment.application.cancel.support.CancelEventRecorder;
import com.chaeyeongmin.payment_sim.payment.application.cancel.transaction.CancelFinalizeTxService;
import com.chaeyeongmin.payment_sim.payment.application.cancel.transaction.CancelPrepareTxService;
import com.chaeyeongmin.payment_sim.payment.application.inquiry.service.impl.PaymentCancelInquiryServiceImpl;
import com.chaeyeongmin.payment_sim.payment.application.inquiry.service.impl.PaymentInquiryServiceImpl;
import com.chaeyeongmin.payment_sim.payment.application.inquiry.transaction.ApprovalInquiryTxService;
import com.chaeyeongmin.payment_sim.payment.application.inquiry.transaction.CancelInquiryTxService;
import com.chaeyeongmin.payment_sim.payment.application.reversal.service.impl.PaymentReversalServiceImpl;
import com.chaeyeongmin.payment_sim.payment.application.reversal.transaction.ReversalFinalizeTxService;
import com.chaeyeongmin.payment_sim.payment.application.reversal.transaction.ReversalPrepareTxService;
import com.chaeyeongmin.payment_sim.van.client.assembler.VanApproveAssembler;
import com.chaeyeongmin.payment_sim.van.client.assembler.VanCancelAssembler;
import com.chaeyeongmin.payment_sim.van.client.assembler.VanInquiryAssembler;
import com.chaeyeongmin.payment_sim.van.client.assembler.VanReversalAssembler;
import com.chaeyeongmin.payment_sim.van.gateway.VanGateway;
import com.chaeyeongmin.payment_sim.payment.domain.card.CardValidationPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class PosTrxValidationTest {
    private static final String OLD = "2301-20261126-0003-0042";
    private static final String VALID = OLD + "-01";

    private final ApprovalPrepareTxService approvalPrepareTxService = mock(ApprovalPrepareTxService.class);
    private final ApprovalFinalizeTxService approvalFinalizeTxService = mock(ApprovalFinalizeTxService.class);
    private final VanGateway vanGateway = mock(VanGateway.class);
    private final VanApproveAssembler vanApproveAssembler = mock(VanApproveAssembler.class);
    private final ApprovalEventRecorder approvalEventRecorder = mock(ApprovalEventRecorder.class);
    private final PaymentAttemptRepository paymentAttemptRepository = mock(PaymentAttemptRepository.class);
    private final VanInquiryAssembler vanInquiryAssembler = mock(VanInquiryAssembler.class);
    private final ApprovalInquiryTxService approvalInquiryTxService = mock(ApprovalInquiryTxService.class);
    private final CancelPrepareTxService cancelPrepareTxService = mock(CancelPrepareTxService.class);
    private final CancelFinalizeTxService cancelFinalizeTxService = mock(CancelFinalizeTxService.class);
    private final VanCancelAssembler vanCancelAssembler = mock(VanCancelAssembler.class);
    private final CancelEventRecorder cancelEventRecorder = mock(CancelEventRecorder.class);
    private final CancelInquiryTxService cancelInquiryTxService = mock(CancelInquiryTxService.class);
    private final PaymentCancelRepository paymentCancelRepository = mock(PaymentCancelRepository.class);
    private final ReversalPrepareTxService reversalPrepareTxService = mock(ReversalPrepareTxService.class);
    private final ReversalFinalizeTxService reversalFinalizeTxService = mock(ReversalFinalizeTxService.class);
    private final VanReversalAssembler vanReversalAssembler = mock(VanReversalAssembler.class);

    @AfterEach
    void 검증_실패_시_DB와_VAN을_호출하지_않는다() {
        verifyNoInteractions(
                approvalPrepareTxService,
                approvalFinalizeTxService,
                vanGateway,
                vanApproveAssembler,
                approvalEventRecorder,
                paymentAttemptRepository,
                vanInquiryAssembler,
                approvalInquiryTxService,
                cancelPrepareTxService,
                cancelFinalizeTxService,
                vanCancelAssembler,
                cancelEventRecorder,
                cancelInquiryTxService,
                paymentCancelRepository,
                reversalPrepareTxService,
                reversalFinalizeTxService,
                vanReversalAssembler);
    }

    @Test
    void approvalRejectsInvalidPosTrx() {
        var service = new PaymentApprovalServiceImpl(
                approvalPrepareTxService,
                approvalFinalizeTxService,
                vanGateway,
                vanApproveAssembler,
                new ApproveRequestValidator(new CardValidationPolicy()),
                approvalEventRecorder);
        assertInvalid(() -> service.approve(new ApproveRequest(OLD, 1000, new CardInput("4242424242424242", "2812"))),
                "INVALID_POS_TRX");
    }

    @Test
    void inquiryRejectsInvalidPosTrx() {
        var service = new PaymentInquiryServiceImpl(
                paymentAttemptRepository,
                vanGateway,
                new InquiryRequestValidator(),
                vanInquiryAssembler,
                approvalInquiryTxService);
        assertInvalid(() -> service.inquire(new InquiryRequest(OLD, 1)),
                "INVALID_POS_TRX");
    }

    @Test
    void cancelRejectsInvalidPosTrx() {
        var service = new PaymentCancelServiceImpl(
                cancelPrepareTxService,
                cancelFinalizeTxService,
                vanGateway,
                new CancelRequestValidator(new CardValidationPolicy()),
                vanCancelAssembler,
                cancelEventRecorder);
        assertInvalid(() -> service.cancel(new CancelRequest(OLD, VALID, 1, "4242424242424242")),
                "INVALID_POS_TRX");
        assertInvalid(() -> service.cancel(new CancelRequest(VALID, OLD, 1, "4242424242424242")),
                "INVALID_ORIGINAL_POS_TRX");
    }

    @Test
    void cancelInquiryRejectsInvalidPosTrx() {
        var service = new PaymentCancelInquiryServiceImpl(
                new CancelInquiryRequestValidator(),
                cancelInquiryTxService,
                paymentCancelRepository,
                vanInquiryAssembler,
                vanGateway);
        assertInvalid(() -> service.inquire(new CancelInquiryRequest(OLD)),
                "INVALID_POS_TRX");
    }

    @Test
    void reversalRejectsInvalidPosTrx() {
        var service = new PaymentReversalServiceImpl(
                new ReversalRequestValidator(),
                reversalPrepareTxService,
                reversalFinalizeTxService,
                vanGateway,
                vanReversalAssembler);
        assertInvalid(() -> service.reverse(new ReversalRequest(OLD, VALID, 1)),
                "INVALID_POS_TRX");
        assertInvalid(() -> service.reverse(new ReversalRequest(VALID, OLD, 1)),
                "INVALID_POS_TRX");
    }

    private void assertInvalid(Executable action, String message) {
        BusinessException error = assertThrows(BusinessException.class, action);
        assertEquals(ResultCode.INVALID, error.getResultCode());
        assertEquals(message, error.getMessage());
    }
}
