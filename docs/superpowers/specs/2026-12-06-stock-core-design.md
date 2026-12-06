# 2단계 설계: 재고 코어 (원장 · 잔액 · 출고 · 반품 · 폐기 · 동시성)

작성일: 2026-12-06 · 상위 기획: [PLANNING.md](../../../PLANNING.md) · 이전 단계: [1단계 기반](2026-12-06-foundation-design.md)

## 1. 의도

재고노트의 핵심인 "재고 = 원장에 쌓인 변동의 합"을 구현한다. 모든 수량 변화는 하나의 서비스 경로를 통과하면서 원장(stock_ledger)에 한 줄을 남기고, 같은 트랜잭션에서 현재고(stock_balance)를 갱신한다.
포트폴리오 관점의 목표는 **동시 출고에서 재고가 음수가 되지 않음을 세 가지 락 방식으로 비교해 수치로 증명**하는 것이다.

## 2. 목표 / 비목표 / 실패 조건

**목표**
- 원장·잔액 구조와 단일 재고 변경 경로(`StockService`)
- 초기 재고 등록, 출고, 고객 반품, 폐기, 정정(역분개)
- 현재고 목록(안전재고 미달 필터), 품목 원장 이력(기간·창고·처리자 필터, 처리자 이름 표시)
- 세 가지 동시성 제어 방식을 설정으로 전환, 동시 출고 테스트로 비교한 결과 문서
- 상태를 바꾸는 POST의 `Idempotency-Key` 처리

**비목표 (2단계에서 안 함)**
- 입고, 공급처 반품, 발주서 — 3단계 (사용자 결정: 입고는 발주서와 함께)
- 재고 이동과 이동중(in_transit) 수량 — 3단계. 컬럼만 0으로 둔다
- 할당(allocated)을 만드는 기능 — MVP에 없음. 컬럼만 0으로 두고 가용 계산식에는 포함
- 실사 조정, 기간별 수불부, 일 마감 스냅샷, 야간 정합성 배치 — 확장 / 4단계
- k6 부하 테스트 — 4단계 (2단계는 JUnit 동시성 테스트로 비교)

**실패 조건**
- 동시 출고 후 on_hand가 음수이거나, 원장 SUM과 on_hand가 다르다.
- 원장 행이 수정·삭제되는 코드 경로가 존재한다.
- `StockService`를 거치지 않고 stock_balance를 바꾸는 코드가 있다.
- 같은 Idempotency-Key 요청이 원장에 두 줄을 남긴다.

## 3. 결정 사항

| 항목 | 결정 | 누가 |
| --- | --- | --- |
| 입고 범위 | 입고·공급처 반품은 3단계(발주서와 함께) | 사용자 |
| 초기 재고 | ADJUSTMENT(+)로 기록, 해당 품목·창고에 원장 기록이 하나도 없을 때만, OWNER·MANAGER | Claude 제안, 사용자 확인 |
| 정정 | 원래 행의 반대 부호 행을 추가, 원래 행과 연결, 1회만, OWNER·MANAGER | Claude 제안, 사용자 확인 |
| 고객 반품 | 원래 출고와 연결하지 않음(판매 문서 없음), 사유 메모 | Claude 제안, 사용자 확인 |
| Idempotency-Key | 재고를 바꾸는 POST 전부 **필수** 헤더 | Claude 제안, 사용자 확인 |
| 수불부·스냅샷 | 4단계 | Claude 제안, 사용자 확인 |
| 동시성 비교 방식 | 접근 A: 세 방식 모두 운영 코드에 두고 설정으로 전환 | 사용자 |

## 4. 접근 방식 비교 (동시성 제어를 어떻게 만들고 비교하나)

| 방식 | 장점 | 단점 |
| --- | --- | --- |
| **A. 세 구현을 운영 코드에 두고 설정으로 전환 (선택)** | 실제 경로(원장+잔액+멱등성) 그대로 비교, 4단계 k6에서도 HTTP로 비교 가능 | 운영에선 하나만 쓰는데 구현이 세 벌 |
| B. 운영은 하나, 비교는 테스트 안 축소판 | 운영 코드 단순 | 수치가 실제 경로의 것이 아님, k6 비교 불가 |
| C. 비교 없이 하나 선택 | 가장 빠름 | 기획서 핵심 도전 과제 누락 — 포트폴리오 목적과 충돌 |

비교 대상 세 방식:
- **PESSIMISTIC**: `SELECT ... FROM stock_balance WHERE item_id=? AND warehouse_id=? FOR UPDATE` 후 검사·갱신
- **CONDITIONAL**: `UPDATE stock_balance SET on_hand = on_hand + :delta, version = version + 1 WHERE item_id=? AND warehouse_id=? AND on_hand + :delta - allocated >= 0` — 영향 행 0이면 재고 부족
- **OPTIMISTIC**: 읽고 → `UPDATE ... WHERE version = :read_version` — 영향 행 0이면 충돌, 트랜잭션 전체를 재시도(최대 10회, 지터 있는 짧은 백오프), 소진 시 409 `STOCK_CONFLICT`

설정: `stock.lock-strategy: PESSIMISTIC | CONDITIONAL | OPTIMISTIC`. 기본값은 비교 결과를 보고 정해 CLAUDE.md와 결과 문서에 기록한다.

## 5. 업무 규칙

| 업무 | API | 원장 유형 / 부호 | 권한 | 규칙 |
| --- | --- | --- | --- | --- |
| 초기 재고 | `POST /api/stocks/opening` | ADJUSTMENT + , reason=OPENING | OWNER·MANAGER | 해당 (품목, 창고)에 **정정되지 않은** 원장 행이 없을 때만(정정 쌍만 있으면 재등록 가능 — 2026-12-06 사용자 결정). 잔액 행을 잠근 뒤 검사. 있으면 409 `OPENING_NOT_ALLOWED` |
| 출고 | `POST /api/issues` | ISSUE − , reason=SALE\|USAGE | 전체 | 가용 재고(on_hand − allocated) 부족 시 409 `INSUFFICIENT_STOCK` |
| 고객 반품 | `POST /api/returns` | RETURN_IN + | 전체 | 메모 필수(사유) |
| 폐기 | `POST /api/disposals` | DISPOSAL − , reason=EXPIRED\|DAMAGED\|OTHER | 전체 | 가용 부족 시 409. OTHER는 메모 필수 |
| 정정 | `POST /api/ledger/{id}/reverse` | 원래 유형, 부호 반대, reason=CORRECTION, reversal_of=원래 id | OWNER·MANAGER | 원래 행이 같은 매장 소속(아니면 404), 정정 행 자체는 정정 불가, 이미 정정됨이면 409 `ALREADY_REVERSED`, 되돌린 결과 가용이 음수가 되면 409 `INSUFFICIENT_STOCK` |

공통
- 요청 본문: `itemId`, `warehouseId`, `qty`(> 0, 소수 3자리, `@Digits(integer=9, fraction=3)`), `memo`(≤ 200, 선택). 부호는 업무가 정한다 — 클라이언트는 양수만 보낸다.
- 품목·창고는 `ItemService.get` / `WarehouseService.get`으로 매장 소속 검증(아니면 404). 비활성 품목·창고면 409 `INACTIVE_TARGET`. 단, 정정은 비활성이어도 허용(실수를 되돌리는 것이므로).
- 발생 시각 `occurred_at`은 서버 현재 시각. 과거 일자 입력은 받지 않는다.
- 처리자 `created_by` = `LoginMember.memberId`.
- 응답: `{ ledgerId, itemId, warehouseId, type, qty(부호 포함), onHand, available }` — 처리 직후 잔액.

## 6. 재고 변경 경로 (단일 진입점)

```
Controller → (IdempotencyService) → StockService.apply(StockChange)
                                      ├─ 대상 검증(매장 소속·활성)
                                      ├─ StockLockStrategy.apply(itemId, warehouseId, delta) → 갱신된 잔액
                                      │     (부족하면 INSUFFICIENT_STOCK)
                                      └─ stock_ledger INSERT
```
- `StockService.apply` 하나만 `stock_balance`를 바꾼다. Repository의 잔액 변경 메서드는 strategy 구현만 호출한다(패키지 비공개 또는 주석으로 명시 + ArchUnit 없이 코드 리뷰로 지킨다).
- 잔액 행이 없을 때(첫 변동): `INSERT INTO stock_balance ... ON CONFLICT DO NOTHING`으로 0 행을 만든 뒤 strategy를 탄다 — 동시 첫 변동에서도 PK 충돌 없음.
- 원장 INSERT와 잔액 갱신은 같은 트랜잭션. OPTIMISTIC의 재시도는 트랜잭션 바깥에서 트랜잭션 전체를 다시 실행한다.

## 7. 조회

| API | 권한 | 내용 |
| --- | --- | --- |
| `GET /api/stocks?warehouseId=&belowSafety=&keyword=&page=&size=` | 전체 | 품목×창고별 on_hand, allocated, available, in_transit, safetyStock(정책 있으면). `belowSafety=true`면 정책이 있고 available < safety_stock 인 것만 — **잔액 행이 없는(재고 0) 정책 품목도 포함**. Querydsl |
| `GET /api/stocks/{itemId}/ledger?warehouseId=&from=&to=&memberId=&page=&size=` | 전체 | 원장 이력 최신순: id, occurredAt, warehouseName, type, reason, qty, memo, createdBy{id,name}, reversalOf, reversed(정정됐는지). from/to는 날짜(Asia/Seoul 기준, to 포함) |

## 8. Idempotency-Key

- 대상: 5절의 POST 5개. 헤더 없으면 400 `IDEMPOTENCY_KEY_REQUIRED`. 키 형식: 1~100자.
- 테이블 `idempotency_record(store_id, idem_key, request_hash, response_status, response_body, created_at)`, PK(store_id, idem_key).
- 처리: 업무 트랜잭션 안에서 레코드를 먼저 INSERT → 업무 수행 → 응답을 같은 행에 저장 → 커밋. 같은 키가 동시에 오면 두 번째는 PK에서 대기하다 첫 번째 커밋 후 충돌 → 저장된 응답을 그대로 반환. 첫 번째가 실패(롤백)하면 레코드도 사라져 재시도 가능.
- 같은 키 + 다른 본문(request_hash = 메서드+경로+본문 SHA-256 불일치) → 422 `IDEMPOTENCY_KEY_REUSED`.
- 업무 오류(409 재고 부족 등)는 저장하지 않는다(롤백) — 재고가 생긴 뒤 같은 키로 재시도 가능.
- 보관 기간 정리(24시간) 배치는 3단계 배치 작업 때 추가.

## 9. 데이터 모델 (Flyway V2)

| 테이블 | 컬럼 | 제약·인덱스 |
| --- | --- | --- |
| stock_balance | item_id, warehouse_id, store_id, on_hand, allocated, in_transit, version, updated_at | PK(item_id, warehouse_id), 수량 NUMERIC(12,3) NOT NULL DEFAULT 0, CHECK on_hand >= 0, allocated >= 0, in_transit >= 0, version BIGINT, 인덱스 (store_id, warehouse_id) |
| stock_ledger | id, store_id, item_id, warehouse_id, type, reason, qty, ref_type, ref_id, reversal_of, occurred_at, created_by, memo, created_at | qty NUMERIC(12,3) <> 0, type CHECK 8종(PLANNING 2절), reason CHECK(OPENING/SALE/USAGE/EXPIRED/DAMAGED/OTHER/CORRECTION, nullable), reversal_of FK self + **부분 유니크 (reversal_of) WHERE reversal_of IS NOT NULL**, created_by FK member, 인덱스 (item_id, warehouse_id, occurred_at), (store_id, created_by, occurred_at) |
| idempotency_record | store_id, idem_key, request_hash, response_status, response_body(TEXT), created_at | PK(store_id, idem_key) |

- 원장은 추가 전용: 엔티티에 setter 없음, Repository에 update/delete 쿼리 없음. DB 트리거로 UPDATE/DELETE를 막는다(`stock_ledger_no_update` — RAISE EXCEPTION). 포트폴리오 설명 포인트.
- `CHECK on_hand >= 0`은 세 방식 공통의 최후 방어선.

## 10. 동시성 테스트와 결과 문서

- `StockConcurrencyTest` — 세 strategy 각각(`@ParameterizedTest` 또는 프로파일별)으로:
  - 시나리오 1: on_hand 50, 100 스레드가 1씩 동시 출고 → 성공 50, `INSUFFICIENT_STOCK` 50, 최종 on_hand 0, 원장 ISSUE 50행, 원장 SUM = on_hand.
  - 시나리오 2: on_hand 100, 출고 60 스레드 + 반품 40 스레드 동시(각 1) → 최종 80, 원장 SUM = on_hand.
  - 시나리오 3: 같은 Idempotency-Key로 10 스레드 동시 출고 → 원장 1행, 모두 같은 응답.
  - 각 방식의 소요 시간(ms)과 OPTIMISTIC 재시도 횟수를 로그로 출력.
- 결과는 `docs/benchmarks/2026-12-stock-lock-comparison.md`에 표(방식, 성공/실패, 최종 재고, 소요 시간, 재시도)와 해석, 선택한 기본값과 이유로 정리. 측정 환경(로컬 Testcontainers, 커넥션 풀 크기)을 함께 적는다.

## 11. 완료 기준

- `./gradlew test` 전부 통과, 세 strategy 모두 동시성 시나리오 통과.
- 결과 문서 작성, 기본 strategy 결정이 CLAUDE.md에 기록.
- Swagger에서 초기재고 → 출고 → 반품 → 폐기 → 정정 → 현재고·원장 조회까지 호출 가능.

## 12. 구현자에게 맡기는 것 (Claude 판단)

- 출고 목적·폐기 사유는 원장 `reason` 컬럼 하나로 표현(유형별 허용값은 서비스에서 검사).
- `ref_type`/`ref_id`는 2단계에선 비워 둔다(정정은 `reversal_of`로 연결). 3단계 입고·이동에서 채운다.
- HikariCP 풀 크기는 기본(10) 유지, 결과 문서에 명시.
- 정정 API 경로는 `/api/ledger/{id}/reverse`(원장 행 기준).
- 원장 조회 페이지 크기 기본 50, 최대 100.
