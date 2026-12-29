package com.chaeyeongmin.payment_sim.infra.repository.impl;

import com.chaeyeongmin.payment_sim.payment.domain.cancel.PaymentCancel;
import com.chaeyeongmin.payment_sim.infra.mybatis.mapper.PaymentCancelMapper;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentCancelRepository;
import com.chaeyeongmin.payment_sim.infra.repository.dto.CancelInsertParam;
import com.chaeyeongmin.payment_sim.infra.repository.dto.CancelResultUpdateParam;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PaymentCancelRepositoryImpl implements PaymentCancelRepository {

    private final PaymentCancelMapper mapper;

    /**
     * cancel posTrx 중복 방어용 단건 조회를 MyBatis mapper에 위임한다.
     */
    @Override
    public Optional<PaymentCancel> findByPosTrx(String posTrx) {
        return mapper.findByPosTrx(posTrx);
    }

    @Override
    public Optional<PaymentCancel> findByOriginalPosTrxAndOriginalAttemptSeq(
            String originalPosTrx,
            int originalAttemptSeq
    ) {
        return mapper.findByOriginalPosTrxAndOriginalAttemptSeq(
                originalPosTrx,
                originalAttemptSeq
        );

    }

    @Override
    // PostgreSQL은 오류 시 트랜잭션 전체를 중단하므로 insert만 savepoint로 되돌린다.
    // 예외는 호출자에게 그대로 전달되며 호출자는 기존 트랜잭션에서 재조회할 수 있다.
    @Transactional(propagation = Propagation.NESTED)
    public Optional<PaymentCancel> insertPendingCancel(CancelInsertParam param) {
        return mapper.insertPendingCancel(param);
    }

    @Override
    public int deletePendingCancel(String posTrx, String originalPosTrx, int originalAttemptSeq) {
        return mapper.deletePendingCancel(posTrx, originalPosTrx, originalAttemptSeq);
    }

    @Override
    public Optional<PaymentCancel> updateCancelResult(CancelResultUpdateParam param) {
        return mapper.updateCancelResult(param);
    }

    @Override
    public Optional<PaymentCancel> updateRecoverableToFinal(CancelResultUpdateParam param) {
        return mapper.updateRecoverableToFinal(param);
    }

    @Override
    public Optional<PaymentCancel> updateUnknownTimeoutToFinal(CancelResultUpdateParam param) {
        // cancel inquiry 복구 전용 update다.
        // SQL의 WHERE가 UNKNOWN_TIMEOUT으로 좁혀져 있어 일반 PENDING 취소 확정과 섞이지 않는다.
        return mapper.updateUnknownTimeoutToFinal(param);
    }

}
