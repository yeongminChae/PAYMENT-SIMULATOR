package com.chaeyeongmin.payment_sim.payment.api.inquiry;

import com.chaeyeongmin.payment_sim.payment.api.common.PosTrxFormat;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.InquiryRequest;
import com.chaeyeongmin.payment_sim.payment.api.inquiry.InquiryValidationError;
import com.chaeyeongmin.payment_sim.common.api.ResultCode;
import com.chaeyeongmin.payment_sim.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InquiryRequestValidator {

    public void validate(InquiryRequest request) {

        InquiryValidationError error = validateAndGetError(request);

        if (error != null) {
            // 수동 검증 실패는 INVALID 업무 예외로 통일한다.
            throw new BusinessException(ResultCode.INVALID, error.code());
        }

    }

    private InquiryValidationError validateAndGetError(InquiryRequest request) {
        // request null 체크
        if (request == null) return InquiryValidationError.INVALID_REQUEST;

        // posTrx 형식 검사
        if (PosTrxFormat.isValid(request.posTrx()) == false)
            return InquiryValidationError.INVALID_POS_TRX;

        // attemptSeq <= 0 체크
        if (request.attemptSeq() <= 0) return InquiryValidationError.INVALID_ATTEMPT_SEQ;

        return null; // OK

    }
}
