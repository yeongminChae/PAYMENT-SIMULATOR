package com.chaeyeongmin.payment_sim.infra.repository.impl;

import com.chaeyeongmin.payment_sim.payment.domain.reversal.PaymentReversal;
import com.chaeyeongmin.payment_sim.infra.mybatis.mapper.PaymentReversalMapper;
import com.chaeyeongmin.payment_sim.infra.repository.PaymentReversalRepository;
import com.chaeyeongmin.payment_sim.infra.repository.dto.ReversalInsertParam;
import com.chaeyeongmin.payment_sim.infra.repository.dto.ReversalResultUpdateParam;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PaymentReversalRepositoryImpl implements PaymentReversalRepository {

    private final PaymentReversalMapper mapper;

    @Override
    public Optional<PaymentReversal> findByReversalPosTrx(String reversalPosTrx) {
        return mapper.findByReversalPosTrx(reversalPosTrx);
    }

    @Override
    public Optional<PaymentReversal> findByOriginalPosTrxAndOriginalAttemptSeq(
            String originalPosTrx,
            int originalAttemptSeq
    ) {
        return mapper.findByOriginalPosTrxAndOriginalAttemptSeq(originalPosTrx, originalAttemptSeq);
    }

    @Override
    // PostgreSQL은 오류 시 트랜잭션 전체를 중단하므로 insert만 savepoint로 되돌린다.
    // 예외는 호출자에게 그대로 전달되며 호출자는 기존 트랜잭션에서 재조회할 수 있다.
    @Transactional(propagation = Propagation.NESTED)
    public Optional<PaymentReversal> insertPendingReversal(ReversalInsertParam param) {
        return mapper.insertPendingReversal(param);
    }

    @Override
    public Optional<PaymentReversal> updateReversalResult(ReversalResultUpdateParam param) {
        return mapper.updateReversalResult(param);
    }

    @Override
    public Optional<PaymentReversal> updateRecoverableToFinal(ReversalResultUpdateParam param) {
        return mapper.updateRecoverableToFinal(param);
    }

    @Override
    public int deletePendingReversal(String reversalPosTrx, String originalPosTrx, int originalAttemptSeq) {
        return mapper.deletePendingReversal(reversalPosTrx, originalPosTrx, originalAttemptSeq);
    }
}
