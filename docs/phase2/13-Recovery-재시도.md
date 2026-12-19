# 13. Recovery 재시도 정책

- 상태: 결정
- 날짜: 2026-12-02
- 해소하는 것: backlog R-07
- 관련: 05 (알림), 12 (원장 대사), DESIGN.md 7.8

## 요점

- **실패 유형마다 재시도 간격을 다르게 둔다.** VAN이 연결을 안 받으면 짧게 자주, 응답이 없으면 간격을 늘리며.
- **재시도를 다 써도 바로 사람에게 넘기지 않는다.** 새 상태 **`WAITING_RECON`(대사 대기)**으로 두고, 다음 날 원장 대사(12)가 VAN 마감 원장으로 확정한다.
- **`MANUAL_REVIEW`는 사람만 풀 수 있는 건에만:** 결과 충돌, 대상 없음, 불변식 위반, 대사 뒤에도 못 푼 건.

## 1. 지금

- 재시도 가능(VAN 연결 안 됨 · 응답 없음)이면 1분 → 5분 → 30분 뒤 다시 묻고, 3회 뒤 `MANUAL_REVIEW` (`DefaultRecoveryRetryPolicy`).
- VAN이 잠깐(30여 분) 멈추면 그동안의 미확정 건이 **전부 사람에게** 넘어간다. 12 대사가 생긴 뒤에는 대부분 다음 날 자동으로 풀릴 건이다.

## 2. 유형별 정책

| 실패 유형 | 예 | 간격 | 재시도 기간 | 다 쓰면 |
|---|---|---|---|---|
| VAN 연결 안 됨 | 조회 요청 미전송 | 30초 → 1 → 2 → 5분 (최대 5분 반복) | 2시간 | `WAITING_RECON` |
| VAN 응답 없음 | 조회 타임아웃 | 1 → 2 → 4 → 8 → 16 → 30분 (최대 30분 반복) | 6시간 | `WAITING_RECON` |
| VAN이 아직 모름 | 조회 결과 "못 찾음" · VAN도 미확정 | 5 → 15 → 30 → 60분 | 대사 전까지 | `WAITING_RECON` |
| 결과 충돌 · 대상 없음 · 불변식 위반 | `TERMINAL_CONFLICT`, `TARGET_NOT_FOUND` | 재시도 없음 | — | **`MANUAL_REVIEW`** (지금과 같음) |
| 정책에 없는 예외 | 전문 오류 등 | 지금과 같음 (기록 후 lease 만료 → 재선점) | — | — |

- 간격과 기간은 설정값이다. 간격에 ±10% 흔들림을 넣어 VAN 복구 순간 한꺼번에 몰리지 않게 한다.
- 재시도는 **조회만** 다시 하는 것이다. 승인 · 취소 요청을 다시 보내지 않는다 (DESIGN.md 4장, 그대로).

## 3. `WAITING_RECON` (대사 대기)

```text
PENDING → RUNNING ─┬─ RESOLVED
                   ├─ RETRY_WAIT → RUNNING
                   ├─ WAITING_RECON ──(12 대사가 확정)──▶ RESOLVED
                   │        └──(대사로도 못 품 · 3일 경과)──▶ MANUAL_REVIEW
                   └─ MANUAL_REVIEW ──(관리자 재대기)──▶ PENDING

어느 상태에서든 ──(사람 조회 충돌, 14 3.2)──▶ MANUAL_REVIEW   (RESOLVED도 다시 연다)
```

- **사람 조회 충돌 (14 3.2):** Task가 없으면 `MANUAL_REVIEW`로 만들고, 있으면 상태와 관계없이 그 행을 `MANUAL_REVIEW`로 바꾼다. 이미 `MANUAL_REVIEW`면 상태는 그대로 두고 알림만 보낸다. 대상당 Task 1행 유니크(`UK_PAYMENT_RECOVERY_TASK_APPROVAL` · `_OPERATION`)는 그대로 둔다. 바꿀 때 `CLAIM_TOKEN` · `LEASE_EXPIRES_AT`을 비우므로, 실행 중(`RUNNING`)이던 워커의 완료 처리는 `CLAIM_TOKEN` 조건으로 빗나간다.

- Worker가 다시 가져가지 않는다 (claim 대상 아님). 대사가 확정하면 대사 트랜잭션에서 `RESOLVED`로 바꾼다.
- 대사가 "다른 확정 · 충돌"로 보고하거나, 3일이 지나도 대사가 풀지 못하면 `MANUAL_REVIEW`로 바꾸고 알린다 (05).
- **운영 확정(04)은 `WAITING_RECON` 건도 받는다.** 담당자가 대사보다 먼저 확인했다면 기다릴 이유가 없다.
- 결제 상태 메시지(02)에서는 미확정, `manualReview = false`로 나간다. 사람이 아직 볼 필요가 없다는 뜻이다.
- 지표: `WAITING_RECON` 건수 (05). 건별 알림은 보내지 않는다. 다만 VAN 연결 실패가 30분 넘게 이어지면 지금처럼 알린다 (05).

## 4. 저장

| 위치 | 바꿈 |
|---|---|
| `PAYMENT_RECOVERY_TASK.RECOVERY_STATUS` | `WAITING_RECON` 추가 (CHECK · 상태별 컬럼 규칙: `NEXT_RETRY_AT` · `CLAIM_TOKEN` · `LEASE_EXPIRES_AT` 모두 NULL) |
| `PAYMENT_RECOVERY_TASK` | `LAST_FAILURE_TYPE`, `FIRST_FAILED_AT` 추가 (유형별 기간 계산) |
| `PAYMENT_RECOVERY_HISTORY` | **모든 상태 전환을 INSERT로 남긴다.** `FROM_STATUS` · `TO_STATUS` · `REASON`(예: `RETRY_EXHAUSTED`, `RECON_RESOLVED`, `INQUIRY_CONFLICT`, `ADMIN_REQUEUE`) 추가. 지금은 시도 결과(`TRY_NO` · `RESULT`)만 남긴다. 시도가 아닌 전환은 `TRY_NO`를 NULL로 둔다 (`TRY_NO`의 `NOT NULL`을 푼다. `UNIQUE (RECOVERY_TASK_ID, TRY_NO)`는 NULL끼리 겹쳐도 허용하고, `CHECK (TRY_NO > 0)`은 NULL이면 통과). 이력 행은 고치거나 지우지 않는다 |
| Task 생성 (`RecoveryTaskMapper.xml`) | `ON CONFLICT DO NOTHING` 제거. 지금은 Task가 이미 있으면 충돌을 조용히 버려 `MANUAL_REVIEW` · 알림이 빠진다. 경로별로 "없으면 INSERT, 있으면 정해진 전환" (위 3장) |
| `RecoveryRetryPolicy` | `canRetry(retryCount)` → `next(failureType, firstFailedAt, retryCount, now)`: 다음 시각 또는 `WAITING_RECON` |

## 5. 구현 작업

| 직접 (어려움) | AI에 맡겨도 됨 |
|---|---|
| 유형별 정책과 `WAITING_RECON` 전이, 대사 확정 · 운영 확정과의 경합 (claimToken 규칙과 함께) | 설정 프로퍼티 · CHECK 제약 · 지표 |
| 실패 유형 분류 확장 ("VAN이 아직 모름"을 예외가 아닌 결과로 구분) | 정책 단위 테스트 표 |

테스트
- VAN 연결 2시간 실패 → `WAITING_RECON`, `MANUAL_REVIEW` 알림 없음 → 다음 날 대사가 확정 → `RESOLVED`
- 조회 타임아웃이 6시간 이어짐 → `WAITING_RECON`
- `TERMINAL_CONFLICT` → 바로 `MANUAL_REVIEW` (지금과 같음)
- `WAITING_RECON` 3일 경과 → `MANUAL_REVIEW` + 알림
- `WAITING_RECON` 건을 운영 확정 → `RESOLVED`
- `RESOLVED` Task가 있는 승인에서 사람 조회 충돌 → 같은 행이 `MANUAL_REVIEW`로 다시 열림, 새 행 없음, 알림
- 전환마다 `PAYMENT_RECOVERY_HISTORY`에 `FROM_STATUS` → `TO_STATUS` 행이 쌓임
