package com.chaeyeongmin.payment_sim.payment.api.approval;

import com.chaeyeongmin.payment_sim.payment.api.common.CardInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * [DTO] 승인 요청(Approve) DTO
 * <p>
 * 목적:
 * - POS가 결제서버에 "승인"을 요청할 때 사용하는 입력 전문
 * <p>
 * 입력 규격(요약):
 * - posTrx : Retail-POS가 전달한 포스TR(거래번호). 예) 2301-20260121-9999-0022-01
 * - amount : 승인 금액(0 초과)
 * - card   : 검증용 카드 입력(민감정보 포함)
 * <p>
 * 보안/운영 주의:
 * - card.pan(카드번호)는 민감정보(PAN)로 저장/로그 출력 금지
 * - 본 DTO는 검증용 입력이며, 저장 시에는 PAN 원문 대신 BIN/last4와 HMAC fingerprint만 저장할 것
 * <p>
 * 비고:
 * - attemptSeq는 클라이언트가 보내지 않음(서버가 승인 시도 번호를 발급)
 */

/*
  // Jackson (@RequestBody / JSON 바인딩)
  // 요청 DTO는 setter 있어야 편집 하기에 쉬우므로 추가
*/
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApproveRequest {

    /**
     * [DTO] 승인 요청
     * - posTrx : 대상 거래번호(포스TR). 예) 2376-20260118-9991-0023-01
     * - amount : 승인 금액(0 초과)
     * - card   : 카드 입력(검증 목적). PAN 원문 저장/로그 금지
     */
    private String posTrx;

    @Positive(message = "amount는 0보다 커야 합니다.")
    private int amount;

    @NotNull(message = "card는 필수입니다.")
    @Valid // 중첩 객체(CardInput) 검증 활성화
    private CardInput card;

}
