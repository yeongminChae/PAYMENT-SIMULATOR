# PA1 PostgreSQL 통일 · Recovery 기본 켜기 — 구현 명세

- 단계: 구현 순서 1단계 (`docs/phase2/README.md`). 일정 W1 (2026-12-21 ~ 12-27, Retail-Platform `docs/phase3.md`)
- 설계: `docs/phase2/05-Recovery-알림-추적.md` 1장, `00-플랫폼-차이.md` D11
- 전제: 기존 데이터는 보존하지 않는다. 마이그레이션 도구 없음 (grilling Q3)
- 브랜치: `develop`에서 `feature/pa1-postgres` → `develop` PR

## 1. 목표

끝나면 이렇게 된다.

- Payment Server · VAN Simulator 모두 **PostgreSQL 하나로만** 뜬다. SQLite 설정 · 스키마 · 의존성 · 프로파일 분기가 없다.
- Recovery 스케줄러 · 배치 · 관리 API가 기본으로 켜진다 (테스트에서만 끈다).
- 모든 통합 테스트가 Testcontainers PostgreSQL에서 돈다.
- 동작(API 응답 · 원장 상태)은 바뀌지 않는다. **기능 변경 없음.** 응답 형식 변경은 PA2다.

## 2. 작업

### 2.1 Payment Server 설정

| # | 파일 | 변경 |
|---|---|---|
| 1 | `application.yml` | 데이터소스를 PostgreSQL로: `url: ${PAYMENT_DB_URL:jdbc:postgresql://localhost:5432/payment_sim}`, `username: ${PAYMENT_DB_USERNAME:postgres}`, `password: ${PAYMENT_DB_PASSWORD:postgres}` (VAN과 같은 방식). `spring.sql.init`은 `schema-postgres.sql` · `data-postgres.sql`, `continue-on-error: false`. `spring.batch.jdbc.initialize-schema: always` |
| 2 | `application.yml` | `payment.recovery.schedule.enabled` 기본 `${PAYMENT_RECOVERY_SCHEDULE_ENABLED:true}` (ADR-0021). 주기 1분 그대로 (ADR-0042) |
| 3 | `application-postgres.yml` | 내용을 기본으로 합쳤으므로 **삭제** |
| 4 | `db/schema.sql` · `db/data.sql` | **삭제** (SQLite 전용) |
| 5 | `build.gradle` | `org.xerial:sqlite-jdbc` 제거, `org.postgresql:postgresql`은 `runtimeOnly` 유지 |

### 2.2 Payment Server 코드

| # | 위치 | 변경 |
|---|---|---|
| 1 | `RecoveryAdminController` · `RecoverySchedulingConfig` · `RecoveryJobScheduler` · `RecoveryBatchConfig` | `@Profile("postgres")` 제거. `RecoveryJobScheduler`의 `@ConditionalOnProperty`는 유지 |
| 2 | SQLite를 전제로 한 우회 · 주석 | 동작은 그대로 두고 주석만 PostgreSQL 기준으로 고친다. 대상: `CancelReservationHandler` 152행 · `ReversalPrepareTxService` 237행(유니크 충돌 처리), `PaymentAttemptMapper` 42행 · XML 219행, `PaymentEventLogRecorder` · `PaymentEventLogRollbackListener`(REQUIRES_NEW 이유). **트랜잭션 구조 변경은 PA3(11)에서 한다** — 여기서 고치지 않는다 |
| 3 | 유니크 충돌 처리 | 두 곳 모두 `insert…` 가 `Optional.empty`(충돌 시 행 없음)와 `DataIntegrityViolationException` 두 경로로 충돌을 받는다. 뒤의 catch는 "SQLite/MyBatis 조합" 때문에 둔 것이다. PostgreSQL에서 어느 경로로 오는지 기존 동시성 테스트로 확인하고, **catch는 지우지 말고 남긴다**(같은 재조회로 가므로 해가 없음). 주석만 "DB · 드라이버에 따라 예외로 올 수 있어 둘 다 받는다"로 고친다 |

### 2.3 VAN Simulator

| # | 위치 | 변경 |
|---|---|---|
| 1 | `application.yml` | `profiles.default: standalone` 제거. `application-postgres.yml` 내용을 기본으로 합치고 파일 삭제 |
| 2 | `application-standalone.yml` | **삭제.** standalone에서는 TCP 핸들러 · 서비스가 모두 `@Profile("postgres")`라 VAN이 아무 요청도 처리하지 못한다 |
| 3 | 핸들러 · 서비스 · `VanTcpServerConfig` · `VanTcpMessageDispatcher` | `@Profile("postgres")` 제거 |

### 2.4 테스트

| # | 대상 | 변경 |
|---|---|---|
| 1 | 공용 컨테이너 | `test/.../support/PostgresTestContainer` (싱글턴, `postgres:17`, `@ServiceConnection` 또는 `@DynamicPropertySource`). 테스트 클래스마다 컨테이너를 새로 띄우지 않는다 |
| 2 | SQLite로 돌던 테스트 5개 | `PaymentFlowIntegrationTest` · `Mvp2PaymentFlowIntegrationTest` · `PaymentApprovalConnectionRefusedIntegrationTest` · `PaymentSimApplicationTests` · `BinCatalogSqlInitializationTest` → 공용 컨테이너로. 테스트 전용 SQLite 파일 경로 · 정리 코드 삭제. 주석의 "SQLite"를 고친다 |
| 3 | 기존 `integration/postgres/` 3개 | 공용 컨테이너로 바꾸고 패키지를 `integration/`으로 올린다 (구분할 이유가 없어짐) |
| 4 | 스케줄러 | `src/test/resources/application.properties`(또는 `application-test.yml`)에서 `payment.recovery.schedule.enabled=false`. Recovery를 직접 부르는 테스트만 켠다 |
| 5 | 테스트 격리 | 테스트마다 고유 posTrx를 쓰는 지금 방식 유지. 컨텍스트를 공유하므로 테이블 전체 삭제는 하지 않는다 |
| 6 | VAN Simulator | 이미 `support/PostgresTestcontainersConfig`가 있다. `VanSimulatorApplicationTest`(standalone 컨텍스트)를 이 설정으로 옮기고 `VanSimulatorPostgresContextTest`와 합친다. Payment 공용 컨테이너도 같은 모양으로 만든다 |

### 2.5 문서 · 실행

| # | 파일 | 변경 |
|---|---|---|
| 1 | `README.md` | 로컬 실행: `docker compose up -d` → `./gradlew :payment-server:bootRun` · `:van-simulator:bootRun`. 프로파일 지정 없음. "단계마다 DB를 새로 만든다 (`docker compose down -v`)" 한 줄. v1 단일 인스턴스 전제 (grilling Q7) |
| 2 | `docs/phase2/00-플랫폼-차이.md` D11 | "해결 (PA1)" 표시 |
| 3 | `docs/eval/PA1-PostgreSQL-통일.md` | 단계 끝에 eval 보고서 (3장 지표) |

## 3. 완료 기준

- [x] `./gradlew build` 통과 (Docker 필요). 테스트 수는 시작 전과 같거나 많다 — 시작 전 수를 eval에 적는다. 예외: VAN은 기동 테스트 2개를 하나로 합쳐(2.4 #6) 162 → 161
- [x] `grep -ri sqlite` 결과가 문서의 이력 서술 외에 없다 (코드 · 설정 · 빌드 · 테스트). 대상은 두 앱 모듈이고, 끝난 실험 기록 `engineering-validation/`과 `.gitignore`는 뺀다
- [x] `grep -r '@Profile("postgres")'` 결과 0
- [x] 로컬: compose PostgreSQL 위에서 Payment · VAN을 프로파일 없이 띄우고 승인 1건 성공, 1분 뒤 Recovery 스케줄러 로그 1줄
- [x] `docker compose down -v` 후 다시 띄워도 스키마 초기화 오류 없음

## 4. 공개 테스트 (먼저 넣음)

| 테스트 | 확인 |
|---|---|
| `DataSourceIsPostgresTest` | 기본 설정으로 뜬 컨텍스트의 `DataSource` 연결 제품명이 `PostgreSQL` |
| `RecoveryBeansPresentTest` | 프로파일 없이 `RecoveryAdminController` · `RecoveryBatchConfig` 빈이 있다 |
| `RecoveryScheduleDefaultTest` | 테스트 설정을 뺀 기본값에서 `payment.recovery.schedule.enabled = true` (`Environment` 또는 `@ConfigurationProperties` 바인딩) |
| `VanHandlersPresentTest` | VAN Simulator가 프로파일 없이 승인 · 취소 · 망취소 · 조회 핸들러 빈 4개를 가진다 |

숨김 테스트(코딩 뒤 넣음): 기존 SQLite 통합 시나리오 전부가 PostgreSQL에서 같은 결과, 유니크 충돌 경합 테스트 2개(취소 예약 · 망취소 준비)가 `DuplicateKeyException` 경로로 기존 응답과 같음.

## 5. 맡는 사람

| 직접 (사용자) | AI (Codex) |
|---|---|
| 2.2 #3 유니크 충돌 처리 확인 — 동시성 테스트가 PostgreSQL에서 같은 응답을 주는지 | 설정 · 의존성 · 프로파일 제거, 파일 삭제 |
| | 테스트 컨테이너 공용화 · SQLite 테스트 이전, README |

## 6. 범위 밖 (다음 단계)

- 응답 봉투 · `resultCode` · posTrx 형식 → PA2
- 이벤트 기록 트랜잭션 이동 · REQUIRES_NEW 정리 → PA3 (11)
- Dockerfile → PA9 (D30). 지금은 compose에 DB만

## 7. 프로그램 목록

담당: `Claude` · `Codex` · `사용자`. 진행 규칙은 Retail-Platform `docs/impl/S0-설계-인프라.md` 3장, 구현 흐름은 `CLAUDE.md` "구현 흐름과 확인 시점". 시작 조건: S0-04(Codex 호출 절차).

| ID | 작업 | 종류 | 대상 | 담당 | 선행 | 상태 | 커밋 · 비고 |
|---|---|---|---|---|---|---|---|
| PA1-01 | 공개 테스트 4개 · 공용 PostgreSQL 컨테이너 | 테스트 | `payment-server/src/test/…` | Claude | — | 완료 | `5028698` (`feature/pa1-postgres`) |
| PA1-02 | 기본 데이터소스를 PostgreSQL로, `application-postgres.yml` 합치고 삭제, Recovery 스케줄 기본 `true` | 설정 | `application.yml` · `application-postgres.yml` | Codex | 01 | 완료 | `4bb0b58` |
| PA1-03 | SQLite 스키마 · 데이터 · 의존성 제거 | 설정 | `db/schema.sql` · `db/data.sql` · `build.gradle` | Codex | 02 | 완료 | `4bb0b58` |
| PA1-04 | Recovery 4곳 `@Profile("postgres")` 제거 | 코드 | `RecoveryAdminController` 등 | Codex | 02 | 완료 | `8909bea` |
| PA1-05 | SQLite 전제 주석 정리 (5곳) | 주석 | 2.2 #2 목록 | Codex | 03 | 완료 | `b79e6f5` |
| PA1-06 | SQLite 통합 테스트 5개 → 공용 컨테이너, `postgres/` 패키지 올리기, 테스트에서 스케줄러 끄기 | 테스트 | 2.4 #2 ~ #5 | Codex | 01, 03 | 완료 | `7bc3696`. 명세 밖 프로파일 검증 테스트 3개도 등록 검증으로 바꿈 (Codex 재호출 1회) |
| PA1-07 | 유니크 충돌 처리 확인 (취소 예약 · 망취소 준비) | 검증 | `CancelReservationHandler` · `ReversalPrepareTxService` | **사용자** | 06 | 완료 | 2026-12-24 Claude 확인 (사용자 결정). ON CONFLICT가 없어 충돌은 항상 `DuplicateKeyException`, 이어서 같은 트랜잭션 재조회가 `25P02`로 실패해 **500**. 취소 · 망취소 모두 재현 → PA1-07b |
| PA1-08 | VAN 프로파일 정리 (standalone 삭제, postgres 기본, `@Profile` 제거) | 설정 · 코드 | `van-simulator` 2.3 | Codex | — | 완료 | `9c5d4c4` |
| PA1-09 | VAN 테스트 정리 (`VanSimulatorApplicationTest` 이전 · 합치기) | 테스트 | `van-simulator/src/test/…` | Codex | 08 | 완료 | `245c3ba`. 기동 테스트 2개 합침 |
| PA1-10 | README 실행 방법, 00 D11 "해결 (PA1)" 표시 | 문서 | `README.md` · `docs/phase2/00-플랫폼-차이.md` | Codex | 02 ~ 09 | 완료 | `ae1ad33` |
| PA1-11 | 검증: `./gradlew build`, `grep sqlite` · `@Profile("postgres")` 0, 로컬 기동 · Recovery 로그 | 검증 | 3장 완료 기준 | Claude | 02 ~ 10 | 완료 | 2026-12-24: build 통과(Payment 510 · VAN 161), grep 0, 로컬 기동 · 승인 · Recovery 1분 주기 · `down -v` 재기동 확인 |
| PA1-07b | 유니크 충돌 시 500 수정 + 회귀 테스트 `PendingInsertConflictIntegrationTest` | 버그 | `PaymentCancelRepositoryImpl` · `PaymentReversalRepositoryImpl` | Codex | 07 | 완료 | `f88cb22`. savepoint(`NESTED`) 방식 (사용자 결정 2026-12-28), Codex 구현 (사용자 결정 2026-12-29). build 통과(Payment 512 · VAN 161). **PA5로 넘김:** 같은 취소 번호를 서로 다른 원거래에 동시에 쓰면 진 쪽 첫 응답이 `RETRY_LATER` (재시도하면 `CONFLICT`). 취소는 충돌 뒤 취소 번호로 재조회하는 코드가 없고, 망취소는 MyBatis 로컬 캐시가 앞선 조회 결과를 돌려준다 (조회에 `flushCache="true"`를 넣으면 `CONFLICT` 확인) |
| PA1-12 | eval 보고서 | 문서 | `docs/eval/PA1-PostgreSQL-통일.md` | Claude | 11, 07b | 완료 | [eval](../eval/PA1-PostgreSQL-통일.md) |
| PA1-13 | PR (`[PA1] PostgreSQL 통일 · Recovery 기본 켜기`) | 운영 | `feature/pa1-postgres` → `develop` | Claude | 12 | 완료 | PR #69. Codex 리뷰 통과 시 Claude가 머지 (사용자 결정 2026-12-29). 다음 단계 PA2 프로그램 목록을 이때 만든다 |
