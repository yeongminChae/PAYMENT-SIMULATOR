package com.chaeyeongmin.payment_sim.payment.api.reversal;

import com.chaeyeongmin.payment_sim.common.api.ResultCode;
import com.chaeyeongmin.payment_sim.common.exception.BusinessException;
import com.chaeyeongmin.payment_sim.payment.api.common.PosTrxFormat;
import org.springframework.stereotype.Component;

@Component
public class ReversalRequestValidator {

    public void validate(ReversalRequest request) {
        if (request == null) {
            throw new BusinessException(ResultCode.INVALID, "INVALID_REQUEST");
        }
        if (!PosTrxFormat.isValid(request.reversalPosTrx())
                || !PosTrxFormat.isValid(request.originalPosTrx())) {
            throw new BusinessException(ResultCode.INVALID, "INVALID_POS_TRX");
        }
    }
}
