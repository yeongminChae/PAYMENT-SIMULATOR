package com.chaeyeongmin.payment_sim.payment.application.event;

import com.chaeyeongmin.payment_sim.payment.application.event.service.PaymentEventLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class PaymentEventLogRollbackListener {

    private final PaymentEventLogService paymentEventLogService;

    /**
     * rollback이 끝난 뒤 충돌 이벤트 로그를 기록한다.
     *
     * <p>
     * 원 결제 트랜잭션이 롤백된 후 별도 트랜잭션에 충돌 요청의 흔적을 남긴다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    public void handle(PaymentEventLogRequestedEvent event) {
        paymentEventLogService.record(event.log());
    }
}
