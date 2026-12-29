# PA2 posTrx 새 형식 · 응답 봉투 · resultCode — 구현 명세 (초안)

- 설계: `docs/phase2/01-posTrx-형식.md`, `00-플랫폼-차이.md` D1 ~ D3 · D20 ~ D24 · D28
- 계약 원본: Retail-Platform `contracts/결제-API.md` 2장 · 4장, `코드-목록.md` 3장
- 브랜치: 최신 `develop`에서 `feature/pa2-api-contract` 하나 → `develop` PR 하나
- 소스 확인 기준: `develop` `45f4a6a` (2026-12-29)

## 1. 목표

- posTrx는 `점포-영업일-POS-거래번호-결제순번`(`2301-20261126-0003-0042-01`)만 받는다. Payment와 VAN이 같은 규칙을 쓴다.
- 결제 API 응답은 `{resultCode, reasonCode, message, data}`이고 `resultCode`는 9개뿐이다.
- 원장(DB) 상태 값은 바꾸지 않는다. 바뀌는 것은 API 응답이다.

## 2. 소스를 훑어 찾은 것

| # | 지금 코드 | PA2에서 |
|---|---|---|
| 1 | `RETRY_LATER` 하나에 뜻이 셋 섞임: 처리 중 / 결과 모름 / **VAN에 안 나감** (`cleanupRequestNotSent`) | `UNKNOWN`+`IN_PROGRESS` / `UNKNOWN` / `NOT_SENT`로 나눔 |
| 2 | 승인은 VAN 연결 실패 때 HTTP 500 | `NOT_SENT` |
| 3 | 승인 조회 중 VAN 타임아웃 · 연결 실패를 잡지 않아 HTTP 500 | `UNKNOWN` |
| 4 | 없는 원거래를 취소하면 `INTERNAL_ERROR` (`ORIGINAL_POS_TRX_LOCK_ROW_NOT_FOUND`) | `NOT_FOUND` |
| 5 | `IllegalArgumentException`을 모두 `INVALID`로 응답. VAN 호출 뒤에 나도 "안 나갔다"는 뜻이 됨 | HTTP 500 (POS는 결과 불명으로 처리) |
| 6 | VAN 거절 코드 `D001`을 `05`로 바꿔 저장해 원래 코드가 사라짐 | `declineCode`는 `D001` 그대로, `reasonCode = ISSUER_DECLINED` |
| 7 | 승인 · 취소 일시를 저장하지 않음. VAN 원장에는 `processedAt`이 있지만 전문으로 보내지 않음 | 3.5 |
| 8 | 취소 · 망취소 · 조회 요청은 posTrx가 비었는지만 검사. VAN 조회 전문도 같음 | 모든 입구에서 형식 검사 |
| 9 | 형식 오류의 사유가 모두 `INVALID_REQUEST` | `INVALID_POS_TRX` · `INVALID_AMOUNT` 등 |

영향받는 테스트: posTrx 문자열을 쓰는 파일이 Payment 41개, VAN 17개. `result_code`를 확인하는 파일이 6개.

## 3. 작업

### 3.1 발급 API 제거
`pos/` 패키지, `PosTrxSequence*`, `POS_TRX_SEQUENCE`, 관련 테스트와 문서 설명을 지운다 (01 "발급 API 제거" 목록).

### 3.2 posTrx 검사
- `^\d{4}-\d{8}-\d{4}-\d{4}-\d{2}$`, 영업일은 실제 날짜(STRICT), 결제순번 `00` 거부
- Payment는 검사기를 하나 만들어 승인 · 조회 · 취소 · 취소 조회 · 망취소가 함께 쓴다. VAN은 `PosTrxProtocolValidator`를 고치고 조회 전문에도 적용한다

### 3.3 응답 봉투와 코드
- `ApiResponse`를 `{resultCode, reasonCode, message, data}`로, `ResultCode`를 9개로 바꾼다. `INTERNAL_ERROR`는 없앤다
- 코드 안의 불변식 오류(`BusinessException(INTERNAL_ERROR)`)는 HTTP 500이 되게 한다. 500 본문은 `UNKNOWN`

### 3.4 결과 → `resultCode` · `reasonCode` 결정 (직접 코딩 후보)

| 결과 | `resultCode` | `reasonCode` |
|---|---|---|
| 승인됨 / 취소됨 / 되돌려짐 | `OK` | — |
| 승인 거절 | `DECLINED` | `ISSUER_DECLINED` |
| 취소 · 망취소 거절 | `DECLINED` | VAN 코드 그대로 |
| 취소 · 망취소 거절인데 VAN 코드가 `ALREADY_CANCELLED` · `ALREADY_REVERSED` | `ALREADY_DONE` | 그 코드 |
| 저장된 취소 · 망취소 성공에 다시 요청 | `ALREADY_DONE` | `ALREADY_CANCELLED` · `ALREADY_REVERSED` |
| 취소 조회에서 이미 취소됨 | `OK` | — |
| 처리 중 (`PROCESSING` · `PENDING`) | `UNKNOWN` | `IN_PROGRESS` |
| `UNKNOWN_TIMEOUT` | `UNKNOWN` | — |
| 업무 규칙으로 막음 | `NOT_ALLOWED` | `CARD_MISMATCH` · `ORIGINAL_NOT_APPROVED` · `ORIGINAL_NOT_REVERSIBLE` |

- 함정: `ORIGINAL_NOT_REVERSIBLE`은 두 군데서 나온다. **VAN이 준 것은 `DECLINED`**(원승인이 거절됨, 돈이 안 빠짐), **Payment가 막은 것은 `NOT_ALLOWED`**(원승인이 승인 상태일 수 있음). 섞이면 POS가 돈이 빠진 거래를 안 빠졌다고 본다

### 3.5 승인 · 취소 일시
- VAN 승인 · 취소 · 조회 응답 전문에 원장의 `processedAt`을 더한다
- Payment는 `PAYMENT_ATTEMPT.APPROVED_AT` · `PAYMENT_CANCEL.CANCELLED_AT`에 저장하고 `+09:00`을 붙여 응답한다. 승인 · 조회 · Recovery 어느 경로로 확정돼도 같은 값이다

### 3.6 요청 · 응답 필드
- 승인 조회 `attemptSeq`, 망취소 `originalAttemptSeq`는 선택. 없으면 마지막 시도
- `cardSummary` → `card {bin8, last4, brand}`. `cancelStatus` · `reversalStatus`는 계약의 값만 쓴다

## 4. 완료 기준

- [ ] `./gradlew build` 통과
- [ ] 결제 API 응답에 옛 코드(`RETRY_LATER` · `*_NOT_ALLOWED` 등)와 `result_code` 필드가 없다
- [ ] 계약 4장의 응답 예시와 필드 이름 · 형식이 같다
- [ ] Payment가 보낸 새 형식 posTrx를 VAN이 승인 · 취소 · 망취소 · 조회에서 받는다
- [ ] 01 "구현 작업" 6번의 재결제 테스트 3가지 통과

## 5. 프로그램 목록

| ID | 작업 | 종류 | 담당 | 선행 | 상태 |
|---|---|---|---|---|---|
| PA2-01 | 공개 테스트 (응답 형식, posTrx 형식, 코드 결정표) | 테스트 | Claude | — | 대기 |
| PA2-02 | 발급 API 제거 (3.1) | 코드 | Codex | — | 완료 |
| PA2-03 | posTrx 검사 + 테스트 posTrx 교체 (3.2) | 코드 · 테스트 | Codex | 02 | 완료 |
| PA2-04 | 응답 봉투 · `ResultCode` 9개 (3.3) | 코드 | Codex | 01 | 대기 |
| PA2-05 | 결과 → `resultCode` · `reasonCode` 결정 (3.4) | 코드 | **사용자** | 01, 04 | 대기 |
| PA2-06 | `NOT_SENT` 분리, 조회 중 VAN 오류, 없는 원거래, 예외 처리 (2장 1 ~ 5) | 코드 | Codex | 05 | 대기 |
| PA2-07 | 시도 순번 선택 (3.6) | 코드 | Codex | 04 | 대기 |
| PA2-08 | 승인 · 취소 일시: VAN 전문 · 컬럼 · 응답 (3.5) | 코드 | Codex | 04 | 대기 |
| PA2-09 | VAN 원래 거절 코드 보존, `card` 필드 (2장 6, 3.6) | 코드 | Codex | 05 | 대기 |
| PA2-10 | 문서: VAN 전문, README, DESIGN, `.run`에 남은 `postgres` 프로파일 | 문서 | Codex | 02 ~ 09 | 대기 |
| PA2-11 | 검증: build, 숨김 테스트, 로컬 승인 · 취소 · 망취소 | 검증 | Claude | 02 ~ 10 | 대기 |
| PA2-12 | eval 보고서, PR | 문서 · 운영 | Claude | 11 | 대기 |

## 6. 범위 밖

- VAN 호출 전 · 후를 모든 예외에 대해 나누는 것 → PA3 (11). PA2는 연결 실패만 `NOT_SENT`로 준다. 나머지는 HTTP 500이고 POS는 결과 불명으로 다룬다
- 카드 봉투 `encryptedCard` → PA4 (09)
- 같은 번호로 취소 재시도, 망취소 번호 = 원승인 번호, `reversalSeq`, 번호 재사용 경합의 첫 응답 → PA5 (10)
- API 키 · 점포 확인(401 · 403) → PA9
- `engineering-validation/ev01`은 끝난 실험이라 고치지 않는다. 발급 API를 지우면 그 스크립트는 옛 커밋에서만 돈다
