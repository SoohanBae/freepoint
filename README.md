# freepoint

회원별 무료 포인트의 적립·취소·사용·사용 취소·만료를 적립 lot과 원장으로 관리하는 REST API입니다.

## 1. 실행

### 환경

- Java 21
- Spring Boot 3.5.15
- Spring Data JPA
- H2
- Gradle

### 테스트와 빌드

```bash
./gradlew test
./gradlew clean build
```

### 로컬 실행

```bash
./gradlew bootRun
```

### Docker 실행

```bash
docker compose up --build
```

Docker에서는 H2 file DB를 `/data/freepoint`에 저장합니다.

| 항목 | URL |
| --- | --- |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |

## 2. DB

물리 모델의 단일 원본은 `domain/model`의 JPA Entity입니다.

[ERD 보기](src/main/resources/erd.png)

### 관계 개요

```text
point_wallet
  ├─ point_operation
  └─ point_lot
       └─ point_lot_entry

point_operation
  ├─ point_lot                 EARN일 때 생성
  └─ point_lot_entry

point_idempotency
  └─ point_operation 결과 참조

point_use_cancel_restoration
  ├─ USE_CANCEL operation
  ├─ 원 USE lot entry
  ├─ 복원 lot entry
  ├─ 선택적 EXPIRE lot entry
  └─ 선택적 신규 보상 lot
```


### `point_wallet`

회원별 현재 스냅샷입니다.

| 주요 컬럼 | 의미 |
| --- | --- |
| `id` | 지갑 ID |
| `user_id` | 외부 회원 ID |
| `available_balance` | 현재 사용 가능 잔액 |
| `next_expire_date` | 사용 가능한 lot 중 가장 빠른 만료일 |

| 제약·인덱스 | 목적 |
| --- | --- |
| `UNIQUE(user_id)` | 회원당 지갑 하나 |
| `(next_expire_date, id)` | 만료 대상 wallet 조회 |

### `point_operation`

회원에게 노출되는 업무 사건 원장입니다.

| 주요 컬럼 | 의미 |
| --- | --- |
| `id` | 포인트 거래 ID |
| `wallet_id` | 대상 지갑 |
| `transaction_type` | 거래 유형 |
| `amount` | signed 금액 |
| `balance_after` | 거래 직후 지갑 잔액 |
| `title` | 사용자 표시 거래명 |
| `display_description` | 사용자 표시 설명 |
| `internal_memo` | 운영 메모, 사용자 미노출 |
| `order_id` | USE 주문 ID |
| `transaction_at` | 실제 업무 시각 |

| 제약·인덱스 | 목적 |
| --- | --- |
| `UNIQUE(order_id)` | 주문당 USE 한 건 |

### `point_lot`

적립의 사용·취소·만료 단위입니다.

| 주요 컬럼 | 의미 |
| --- | --- |
| `point_operation_id` | 원 EARN operation |
| `wallet_id` | 소유 지갑 |
| `original_amount` | 원 적립액 |
| `remaining_amount` | 현재 잔여액 |
| `earn_type` | 적립 유형 |
| `expire_date` | 만료일 |
| `earn_at` | 적립 시각 |

적립 유형:

- `PURCHASE_REWARD`
- `REVIEW_REWARD`
- `EVENT`
- `MANUAL`
- `USE_CANCEL_EXPIRED_RESTORE`

| 제약·인덱스 | 목적 |
| --- | --- |
| `UNIQUE(point_operation_id)` | EARN당 lot 하나 |
| `(wallet_id, earn_type, expire_date, earn_at, id)` | 사용 후보 조회 |
| `(wallet_id, expire_date, id)` | 만료 lot 조회 |

### `point_lot_entry`

lot별 signed 금액 원장입니다.

| 주요 컬럼 | 의미 |
| --- | --- |
| `point_lot_id` | 변경 대상 lot |
| `point_operation_id` | 변경 원인 operation |
| `transaction_type` | 변경 유형 |
| `amount` | signed 증감액 |
| `lot_balance_after` | 변경 직후 lot 잔액 |
| `transaction_at` | 업무 시각 |

```text
UNIQUE(point_operation_id, point_lot_id, transaction_type)
```

같은 operation이 같은 lot에 같은 유형의 entry를 중복 생성하는 것을 방지합니다.

### `point_use_cancel_restoration`

사용 취소가 어느 USE 배분을 복원했는지 기록합니다.

| 주요 컬럼 | 의미 |
| --- | --- |
| `use_cancel_operation_id` | 이번 사용 취소 |
| `source_use_lot_entry_id` | 원 USE 배분 |
| `restore_lot_entry_id` | 원 lot 복원 entry |
| `expire_lot_entry_id` | 만료 원 lot의 즉시 만료 entry |
| `new_lot_id` | 만료분 보상 신규 lot |

유효한 원 lot 복원은 `expire_lot_entry_id`, `new_lot_id`가 null입니다. 만료된 원 lot 복원은 두 값이 모두 존재합니다.

### `point_idempotency`

| 주요 컬럼 | 의미 |
| --- | --- |
| `transaction_type` | 멱등 범위 |
| `request_id` | 재시도 키 |
| `point_operation_id` | 성공 결과 |

제약:

- `UNIQUE(transaction_type, request_id)`
- `UNIQUE(point_operation_id)`

### `point_policy`

| 주요 컬럼 | 의미 |
| --- | --- |
| `policy_key` | 정책 종류 |
| `policy_value` | 정책 값 |
| `effective_from` | 적용 시작, 포함 |
| `effective_to` | 적용 종료, 미포함 |

과제상에서 기본으로 등록한 정책의 기본 유효 기간은 `[2026-01-01 00:00, 2027-01-01 00:00)`입니다. 거래 시점에 같은 키의 유효 정책이 정확히 하나여야 하며, 없거나 중복되면 `POINT_POLICY_CONFIGURATION_INVALID`로 실패합니다.

## 3. API별 처리 및 저장 시나리오

| Method | Path | 설명 |
| --- | --- | --- |
| `POST` | `/api/v1/users/{userId}/points/wallet` | 회원 지갑 생성 |
| `POST` | `/api/v1/points/earn` | 일반 적립 |
| `POST` | `/api/v1/admin/users/{userId}/points/manual-earns` | 관리자 수기 지급 |
| `POST` | `/api/v1/points/earn/cancel` | 적립 취소 |
| `POST` | `/api/v1/points/use` | 주문 포인트 사용 |
| `POST` | `/api/v1/points/use/cancel` | 주문 포인트 사용 취소 |
| `GET` | `/api/v1/users/{userId}/points/balance` | 잔액과 30일 내 만료 예정액 조회 |

### 응답 규칙

- 신규 지갑·거래 생성: `201 Created`
- 기존 지갑 반환 또는 멱등 재요청: `200 OK`
- `transactionAt`은 실제 업무 시각인 `point_operation.transaction_at`

아래 ID는 설명을 위한 예시입니다.

### 3.1 지갑 생성

```text
POST /api/v1/users/10001/points/wallet
```

처리:

1. `user_id=10001` 지갑 조회
2. 없으면 잔액 0으로 INSERT
3. 동시 INSERT UK 충돌 시 재조회
4. 신규 `201`, 기존 `200`

`point_wallet`

| id | user_id | available_balance | next_expire_date |
| ---: | ---: | ---: | --- |
| 1 | 10001 | 0 | null |


### 3.2 일반 적립

```json
{
  "requestId": "earn-A",
  "userId": 10001,
  "amount": 1000,
  "expireDate": "2026-06-30",
  "earnType": "EVENT"
}
```

처리:

1. 적립 유형과 만료일 검증
2. 멱등 조회
3. wallet lock과 만료 선 정산
4. 1회 적립·보유 한도 검증
5. EARN operation, lot, EARN entry 생성
6. wallet 스냅샷과 멱등 결과 저장

`point_operation`

| id | type | amount | balance_after |
| ---: | --- | ---: | ---: |
| 10 | EARN | +1,000 | 1,000 |

`point_lot`

| id | operation_id | original | remaining | earn_type | expire_date |
| ---: | ---: | ---: | ---: | --- | --- |
| 100 | 10 | 1,000 | 1,000 | EVENT | 2026-06-30 |

`point_lot_entry`

| id | lot_id | operation_id | type | amount | lot_balance_after |
| ---: | ---: | ---: | --- | ---: | ---: |
| 1000 | 100 | 10 | EARN | +1,000 | 1,000 |

`point_idempotency`

| type | request_id | operation_id |
| --- | --- | ---: |
| EARN | earn-A | 10 |

### 3.3 관리자 수기 지급

```text
POST /api/v1/admin/users/10001/points/manual-earns
```

일반 적립과 같은 테이블을 변경하지만:

- `earnType`은 서버가 `MANUAL`로 고정
- operation title은 `관리자 수기 지급`
- 사용 시 일반 적립보다 먼저 차감

### 3.4 적립 취소

조건:

- 원 EARN과 요청 회원이 일치
- 원 lot에 USE 이력이 없음
- 원 lot이 만료되지 않음
- 취소액이 lot 잔여액 이하

원 적립 1,000 중 300 취소:

`point_operation`

| id | type | amount | balance_after |
| ---: | --- | ---: | ---: |
| 11 | EARN_CANCEL | -300 | 700 |

`point_lot`

| id | original | remaining |
| ---: | ---: | ---: |
| 100 | 1,000 | 700 |

`point_lot_entry`

| lot_id | operation_id | type | amount | lot_balance_after |
| ---: | ---: | --- | ---: | ---: |
| 100 | 11 | EARN_CANCEL | -300 | 700 |

한 번이라도 USE entry가 생긴 적립은 이후 사용 취소로 금액이 복원됐더라도 적립 취소할 수 없습니다.

### 3.5 주문 사용

초기 lot:

| lot | 유형 | 만료일 | 잔액 |
| --- | --- | --- | ---: |
| M | MANUAL | 2026-12-31 | 500 |
| A | EVENT | 2026-06-10 | 1,000 |
| B | EVENT | 2026-07-10 | 1,000 |

1,200 사용 시:

```text
M에서 500
A에서 700
```

`point_operation`

| id | type | amount | balance_after | order_id |
| ---: | --- | ---: | ---: | --- |
| 20 | USE | -1,200 | 1,300 | ORDER-001 |

`point_lot_entry`

| id | lot | operation | type | amount | lot_balance_after |
| ---: | --- | ---: | --- | ---: | ---: |
| 2000 | M | 20 | USE | -500 | 0 |
| 2001 | A | 20 | USE | -700 | 300 |

사용 응답의 `allocations`에는 다음이 포함됩니다.

- USE lot entry ID
- USE operation ID
- 원 EARN operation ID
- lot별 사용액
- 만료일
- MANUAL 여부

잔액이 부족하면 일부 사용하지 않고 operation과 entry 모두 생성하지 않습니다.

### 3.6 유효한 적립의 사용 취소

과제 요구사항은 사용 시 우선순위(MANUAL → 만료일 짧은 순)만 명시하고, 사용 취소 시 어느 USE 배분부터 복원할지는 적지 않습니다. 본 구현은 **사용 우선순위의 역순**으로 복원합니다.

```text
복원 우선순위 = 만료일 짧은 순 → MANUAL 순 → USE entry id ASC
```

- 만료일은 취소 시점 기준으로 이미 지난 lot도 포함합니다. 만료 lot은 원 lot 복원 후 즉시 만료·보상 적립(§3.7)합니다.
- MANUAL은 사용 시 가장 먼저 차감되므로, 복원 시에는 만료일이 같은 lot들보다 **마지막**에 복원합니다.
- 동일 만료일·동일 유형이면 USE entry id로 안정적으로 정렬합니다.

원 USE:

```text
entry 2000: M(MANUAL, 2026-12-31) -500
entry 2001: A(EVENT, 2026-06-10) -300
```

600 취소 (A → M 순, 만료일 짧은 A를 먼저):

```text
A에 300 복원
M에 300 복원
```

`point_operation`

| id | type | amount |
| ---: | --- | ---: |
| 21 | USE_CANCEL | +600 |

`point_lot_entry`

| id | lot | operation | type | amount |
| ---: | --- | ---: | --- | ---: |
| 2002 | A | 21 | USE_CANCEL | +300 |
| 2003 | M | 21 | USE_CANCEL | +300 |

`point_use_cancel_restoration`

| cancel_op | source_use_entry | restore_entry | expire_entry | new_lot |
| ---: | ---: | ---: | --- | --- |
| 21 | 2001 | 2002 | null | null |
| 21 | 2000 | 2003 | null | null |

원 USE entry별 취소 가능 금액:

```text
abs(USE entry.amount)
- SUM(해당 USE entry에서 이미 복원한 금액)
```

이 방식으로 여러 번의 부분 취소를 처리합니다.

### 3.7 만료된 적립의 사용 취소

원 적립이 이미 만료됐다면 그대로 복원할 수 없으므로 다음 사건을 한 트랜잭션에서 기록합니다.

1. `USE_CANCEL`: 원 lot 복원
2. `EXPIRE`: 복원된 만료분 즉시 만료
3. `EARN`: 7일 보상 신규 lot 생성

만료된 사용분 900 취소 예시:

`point_operation`

| id | type | amount | 의미 |
| ---: | --- | ---: | --- |
| 30 | USE_CANCEL | +900 | 원 사용 취소 |
| 31 | EXPIRE | -900 | 만료된 원 lot 복원분 즉시 만료 |
| 32 | EARN | +900 | 사용 취소 보상 신규 적립 |

원 lot entry:

| id | lot | operation | type | amount | 잔액 |
| ---: | --- | ---: | --- | ---: | ---: |
| 3000 | A | 30 | USE_CANCEL | +900 | 900 |
| 3001 | A | 31 | EXPIRE | -900 | 0 |

신규 보상 lot:

| id | operation | original | remaining | type | expire_date |
| ---: | ---: | ---: | ---: | --- | --- |
| 301 | 32 | 900 | 900 | USE_CANCEL_EXPIRED_RESTORE | 취소일 + 7일 |

복원 관계:

| cancel_op | source_use_entry | restore_entry | expire_entry | new_lot |
| ---: | ---: | ---: | ---: | ---: |
| 30 | 원 USE entry | 3000 | 3001 | 301 |

최종적으로 잔액은 취소액만큼 증가하며 원 적립 복원, 만료, 보상 적립의 이유가 모두 원장에 남습니다.

### 3.8 만료

만료 lot마다 별도 EXPIRE operation을 만듭니다.

초기:

| lot | expire_date | remaining |
| --- | --- | ---: |
| A | 오늘 | 400 |
| B | 오늘 | 200 |
| C | 5일 뒤 | 500 |

처리:

`point_operation`

| id | type | amount | balance_after |
| ---: | --- | ---: | ---: |
| 40 | EXPIRE | -400 | 700 |
| 41 | EXPIRE | -200 | 500 |

결과:

```text
A.remaining = 0
B.remaining = 0
C.remaining = 500
wallet.balance = 500
wallet.nextExpireDate = C.expireDate
```

만료는 외부 요청이 아니므로 멱등 레코드를 만들지 않습니다. 이미 만료한 lot은 잔여액이 0이므로 다시 처리되지 않습니다.

### 3.9 잔액 조회

```text
GET /api/v1/users/{userId}/points/balance
```

반환 정보:

- 현재 사용 가능 잔액
- 가장 빠른 만료 예정일
- 조회일 다음 날부터 30일 이내 만료되는 잔여 포인트 합계

`nextExpireDate <= currentDate`이면 먼저 해당 회원의 만료 lot을 정산합니다. 현재 잔액은 지갑 스냅샷에서 읽고, 30일 내 만료 예정액만 유효한 lot에서 합산합니다.

## 4. 전체 시나리오

과제 요구사항 예시와 동일한 흐름입니다. `PointAcceptanceScenarioTest`에서 검증합니다.

1. A 적립 1,000
2. B 적립 500
3. 주문 C에서 1,200 사용
4. A에서 1,000, B에서 200 차감
5. A 만료일 도래
6. 주문 C 사용 1,100 취소

사용 취소는 §3.6 복원 우선순위(만료일 짧은 순 → MANUAL 순)를 따릅니다. A(만료일 1일)와 B(만료일 365일) 중 A가 먼저 복원 대상이 됩니다.

1. A 사용분 1,000을 원 A lot에 복원
2. A는 만료됐으므로 복원된 1,000을 즉시 만료
3. 1,000을 7일 보상 lot E로 신규 적립
4. 남은 취소액 100을 B 사용분에서 복원 (B: 300 → 400)

1,100 취소 직후:

| lot | remaining |
| --- | ---: |
| A 원 lot | 0 |
| B 원 lot | 400 |
| E 보상 신규 lot | 1,000 |

```text
최종 잔액 = 1,400
원 사용의 남은 취소 가능 금액 = 100  (B 사용분 200 중 100만 복원됨)
```

이후 B 사용분 100을 추가 취소하면 B lot은 400 → 500이 됩니다.

생성 operation:

| type | amount |
| --- | ---: |
| A EARN | +1,000 |
| B EARN | +500 |
| C USE | -1,200 |
| C USE_CANCEL | +1,100 |
| A 복원분 EXPIRE | -1,000 |
| E 보상 EARN | +1,000 |

## 5. 배치와 대사

### 만료 정책

```text
currentDate >= expireDate
```

`expireDate` 당일 00:00부터 해당 lot을 사용할 수 없으며, 별도 status가 아니라 날짜로 만료 여부를 판정합니다.

배치가 아직 실행되지 않았더라도 만료된 lot은 사용할 수 없습니다. `wallet.nextExpireDate <= currentDate`이면 쓰기 명령과 잔액 조회 전에 해당 회원의 만료분을 먼저 정산합니다.

사용 취소로 만료된 원 lot의 포인트가 복원되면 즉시 만료 처리하고, `USE_CANCEL_EXPIRED_RESTORE_DAYS` 정책에 따라 기본 7일의 보상 lot을 새로 생성합니다.

### 스케줄

| 작업 | 기본 시각 |
| --- | --- |
| 만료 | 매일 00:00 |
| 대사 | 매일 04:00 |

만료 대상은 `next_expire_date <= currentDate`인 wallet을 한 번에 조회합니다.

각 wallet을 독립 트랜잭션으로 처리해 한 회원의 실패가 전체 배치를 롤백하지 않도록 했습니다.

### 대사 항목

- wallet 잔액과 사용 가능한 lot 잔여액 합계
- wallet 다음 만료일과 lot 최소 만료일
- lot 잔액과 lot entry signed 합계
- USE operation 금액과 USE entry 합계
- USE_CANCEL operation 금액과 복원 entry 합계

불일치는 로그로 보고하며 자동 수정하지 않습니다.

현재 만료 대상 범위는 JVM 메모리에 기록하므로 프로세스 재시작과 다중 인스턴스를 지원하지 않습니다. 실제 운영에서는 Spring Batch 실행 이력 또는 별도 배치 테이블이 필요합니다.

## 6. 설계

### 원장과 스냅샷

포인트 변경의 근거는 원장이며 지갑과 lot의 현재값은 빠른 검증을 위한 스냅샷입니다.

| 데이터 | 역할 |
| --- | --- |
| `point_operation` | 회원에게 보이는 적립·사용·취소·만료 사건 |
| `point_lot_entry` | 적립 lot별 signed 금액 원장 |
| `point_use_cancel_restoration` | 원 USE 배분과 사용 취소 복원의 연결 |
| `point_wallet.available_balance` | 현재 잔액 스냅샷 |
| `point_wallet.next_expire_date` | 가장 빠른 만료일 스냅샷 |
| `point_lot.remaining_amount` | lot 잔여액 스냅샷 |

명령 처리 중 회원 전체 원장을 매번 합산하지 않습니다. 잠긴 지갑의 스냅샷으로 검증하고, 원장과 스냅샷을 같은 트랜잭션에서 변경합니다. 전체 합산 검증은 대사 배치가 담당합니다.

### 적립 lot

적립마다 다음 값이 다르므로 하나의 잔액으로만 관리하지 않고 lot으로 분리했습니다.

- 원 적립액과 현재 잔여액
- 적립 유형
- 만료일
- 적립 시각

사용 순서:

1. `MANUAL` 우선
2. 만료일이 빠른 순
3. 적립 시각이 빠른 순
4. lot ID 순

### 원장 부호

| 유형 | 부호 |
| --- | ---: |
| `EARN` | `+` |
| `USE_CANCEL` | `+` |
| `EARN_CANCEL` | `-` |
| `USE` | `-` |
| `EXPIRE` | `-` |

### 주요 불변식

```text
wallet.availableBalance
  = SUM(만료되지 않은 lot.remainingAmount)

wallet.nextExpireDate
  = MIN(잔액이 있고 만료되지 않은 lot.expireDate)

lot.remainingAmount
  = SUM(lotEntry.amount)

0 <= wallet.availableBalance
0 <= lot.remainingAmount <= lot.originalAmount
```

### 애플리케이션 구조

```text
api(Controller, Scheduler)
        ↓
application/usecase
        ↓
application/service
        ├─→ infrastructure/repository
        └─→ domain

infrastructure/repository → domain
domain → 다른 프로젝트 레이어 의존 없음
```

| 구성 | 책임 |
| --- | --- |
| Controller | HTTP, Validation, DTO 변환, HTTP status |
| UseCase | 시간·멱등·트랜잭션·만료·Service 실행 순서 |
| Service | 적립·사용·복원·정책·조회 등 단위 기능 |
| Domain Entity | 상태 변경과 기본 불변식 |
| Repository | JPA 조회, 락, 정렬, 대사 쿼리 |

 UseCase는 오케스트레이션만 수행하고 Service가 다른 Service를 호출하지 않도록 했습니다. 레이어 의존 규칙은 `PointArchitectureTest`로 검증합니다.

#### 쓰기 명령 공통 흐름

```text
Controller → Command → PointCommandUseCase
  → Clock 1회 조회
  → 멱등 결과 사전 조회                     [TX 밖]
  → point_wallet 비관적 쓰기 락             [TX 안]
  → 도래한 만료분 선 정산
  → 정책·업무 규칙 검증
  → operation / lot / entry / restoration 저장
  → wallet·lot 스냅샷 갱신
  → 멱등 결과 저장
  → commit
  → Result → Response
```

지갑 생성은 포인트 거래가 아니므로 operation과 멱등 레코드를 만들지 않습니다.

### 멱등성과 동시성

#### 멱등성

적립·적립 취소·사용·사용 취소는 호출자가 만든 `requestId`를 사용합니다.

```text
UNIQUE(transaction_type, request_id)
```

- 같은 키와 같은 업무 필드: 기존 `point_operation.id`로 replay
- 같은 키와 다른 업무 필드: `REQUEST_ID_ALREADY_USED`
- 실패하여 거래가 생성되지 않은 요청: 같은 키로 재시도 가능

동시 요청은 둘 다 사전 조회를 통과할 수 있으므로 DB unique constraint를 최종 방어선으로 사용합니다.

```text
두 요청이 동시에 INSERT 시도
→ 하나만 성공
→ 다른 요청은 DataIntegrityViolationException
→ 멱등 레코드 재조회
→ 필드가 같으면 정상 replay
```

멱등 테이블에는 응답 본문 전체가 아니라 결과 operation ID를 저장합니다. replay 시 현재 DB 상태로 결과를 재구성하므로 거래 ID는 같지만 `availableBalance`는 최초 응답 시점과 달라질 수 있습니다.

#### `requestId`와 `orderId`

| 값 | 의미 | DB 제약 |
| --- | --- | --- |
| `requestId` | API 재시도 키 | `(transaction_type, request_id)` UK |
| `orderId` | 주문 사용 업무 키 | `point_operation.order_id` UK |

서로 다른 `requestId`를 사용해도 동일 주문은 한 번만 사용할 수 있습니다.

#### 동시성

모든 회원 포인트 변경은 `point_wallet`을 `PESSIMISTIC_WRITE`로 조회합니다.

```text
회원 A의 적립·사용·취소·만료 → 같은 wallet 행에서 직렬화
회원 B의 명령                 → 다른 wallet 행이므로 병렬 처리 가능
```

잔액 1,000에서 800 사용 요청 두 개가 동시에 들어오면:

1. 첫 요청이 wallet lock 획득 후 잔액을 200으로 변경
2. 두 번째 요청은 lock 해제 후 잔액 200을 조회
3. 두 번째 요청은 잔액 부족으로 실패

최종 잔액은 음수가 되지 않으며 실패 요청의 원장은 생성되지 않습니다.

### 최대값 정책

| 정책 | 기본값 |
| --- | ---: |
| `MAX_EARN_AMOUNT_PER_REQUEST` | 100,000 |
| `MAX_BALANCE_PER_USER` | 200,000 |

최대값을 코드에 하드코딩하지 않고 `point_policy`에서 조회합니다. 사용 취소는 신규 혜택이 아니라 기존 사용의 원상 복구이므로 최대 보유 한도를 적용하지 않습니다.


## 7. 제한 사항

- 멱등 응답 본문 전체를 저장하지 않습니다.
- 배치는 API 프로세스의 `@Scheduled`로 실행됩니다.
- 정책 등록 API와 정책 기간 중첩 저장 방지는 구현하지 않았습니다.
- 인증·인가와 외부 회원·주문 검증은 범위에서 제외했습니다.
