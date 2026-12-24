package com.chaeyeongmin.payment_sim.payment.application.event;

import com.chaeyeongmin.payment_sim.payment.application.event.service.PaymentEventLogService;
import com.chaeyeongmin.payment_sim.infra.repository.dto.PaymentEventLogInsertParam;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PaymentEventLogRecorder {

    private final PaymentEventLogService paymentEventLogService;
    private final ApplicationEventPublisher eventPublisher;

    public void record(PaymentEventLogInsertParam event) {
        paymentEventLogService.record(event);
    }

    /**
     * 충돌 이벤트는 비즈니스 예외로 원 트랜잭션이 rollback된 뒤 남긴다.
     *
     * <p>
     * 원 결제 트랜잭션의 롤백 후 별도 트랜잭션에서 기록하도록
     * 즉시 저장하지 않고 rollback 이벤트로 넘긴다.
     */
    public void recordAfterRollback(PaymentEventLogInsertParam event) {
        eventPublisher.publishEvent(new PaymentEventLogRequestedEvent(event));
    }
}
