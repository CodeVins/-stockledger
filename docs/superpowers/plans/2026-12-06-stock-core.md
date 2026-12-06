# 2단계 재고 코어 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 원장·잔액 기반 재고 변경 경로와 초기재고·출고·고객반품·폐기·정정 API, 현재고·원장 조회를 만들고, 세 가지 동시성 제어 방식을 같은 실제 경로에서 비교한다.

**Architecture:** 모든 수량 변경은 `StockMovementService`(멱등성·재시도 감싸기) → `StockService.apply(StockChange)`(대상 검증 → `StockLockStrategy` → 원장 INSERT) 한 경로만 탄다. 잔액 SQL은 strategy 구현 안에서 `JdbcTemplate`로 명시적으로 작성한다. 조회는 Querydsl.

**Tech Stack:** 1단계와 동일 (Spring Boot 3.5.16, PostgreSQL 17, Flyway, Querydsl 5.1, Testcontainers 1.21.4).

**Spec:** `docs/superpowers/specs/2026-12-06-stock-core-design.md`

## Global Constraints

- 1단계 규칙 전부 유지(CLAUDE.md 핵심 원칙): storeId는 `LoginMember`에서만, 다른 매장 → 404, 에러는 `BusinessException(ErrorCode)`.
- `stock_balance`를 바꾸는 SQL은 `domain/stock/strategy/` 구현과 `StockService.ensureBalance`에만 존재한다.
- 원장(`stock_ledger`)은 INSERT만. 엔티티는 `@org.hibernate.annotations.Immutable`, DB 트리거로 UPDATE/DELETE 거부.
- 요청 수량은 양수: `@NotNull @DecimalMin(value="0", inclusive=false) @Digits(integer=9, fraction=3)`. 부호는 서버가 정한다.
- memo ≤ 200자.
- 재고를 바꾸는 POST 5개는 `Idempotency-Key` 헤더 필수(1~100자), 응답 201.
- 설정 `stock.lock-strategy`: `PESSIMISTIC | CONDITIONAL | OPTIMISTIC`, 비교 전 기본값 `PESSIMISTIC`.
- 발생 시각은 서버 현재 시각(`Instant.now()`), 날짜 필터는 Asia/Seoul 기준.
- 파일 수정은 Edit 도구 또는 heredoc/sed (이 PC의 `python`은 동작하지 않음).
- 각 태스크 커밋에 CLAUDE.md 갱신 포함, 커밋 메시지 끝 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. 정책만 있고 재고 기록이 없는 품목(재고 0)이 `belowSafety=true` 목록에 빠짐 → 정책 upsert 시 0 잔액 행을 만들어 목록에 나와야 한다. (Task 6 테스트)
2. 초기재고를 동시에 두 번 요청 → 둘 다 성공하면 재고가 두 배. 하나만 성공, 다른 하나는 409. (Task 4 테스트, 부분 유니크 인덱스)
3. 같은 행을 동시에 두 번 정정 → 정정 행 1개만. (Task 5 테스트, 부분 유니크 인덱스)
4. 낙관적 락에서 재시도 소진 → 500이 아니라 409 `STOCK_CONFLICT`, 원장·잔액 불변. (Task 2 테스트)
5. 원장 조회 기간 `to` 당일 23:59 KST 기록이 빠짐 → to 날짜 포함. (Task 6 테스트)

---

## File Structure

```
backend/src/main/resources/db/migration/V2__stock_core.sql
backend/src/main/java/com/stockledger/
  domain/stock/
    StockBalance.java              # 조회용 엔티티 (PK item_id+warehouse_id, @IdClass StockBalanceId)
    StockLedger.java               # @Immutable 원장 엔티티
    LedgerType.java, LedgerReason.java
    StockChange.java               # record: 변경 요청
    BalanceSnapshot.java           # record(onHand, allocated)
    StockService.java              # apply(StockChange), ensureBalance(...)
    StockCommandExecutor.java      # 트랜잭션 + 낙관적 재시도
    StockMovementService.java      # 업무 5종 (멱등성 포함)
    StockMovementController.java
    StockQueryService.java, StockQueryController.java
    StockBalanceRepository.java (+Custom/Impl), StockLedgerRepository.java (+Custom/Impl)
    strategy/StockLockStrategy.java, LockStrategyType.java, PessimisticLockStrategy.java,
             ConditionalUpdateStrategy.java, OptimisticLockStrategy.java, OptimisticConflictException.java
    dto/...
  global/idempotency/IdempotencyService.java
backend/src/test/java/com/stockledger/domain/stock/...
docs/benchmarks/2026-12-stock-lock-comparison.md
```

---

### Task 1: V2 스키마 + 원장·잔액 엔티티

**Files:**
- Create: `V2__stock_core.sql`, `StockBalance.java`, `StockBalanceId.java`, `StockLedger.java`, `LedgerType.java`, `LedgerReason.java`, `StockBalanceRepository.java`, `StockLedgerRepository.java`
- Test: `domain/stock/StockSchemaTest.java`

**Interfaces:**
- Produces: `enum LedgerType { RECEIPT, ISSUE, RETURN_IN, RETURN_OUT, DISPOSAL, TRANSFER_OUT, TRANSFER_IN, ADJUSTMENT }`, `enum LedgerReason { OPENING, SALE, USAGE, EXPIRED, DAMAGED, OTHER, CORRECTION }`.
- Produces: `StockLedger(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason, BigDecimal qty, Long reversalOf, Instant occurredAt, Long createdBy, String memo)`; getter만.
- Produces: `StockLedgerRepository extends JpaRepository<StockLedger, Long>` + `existsByItemIdAndWarehouseId(Long, Long)`, `findByIdAndStoreId(Long, Long)`, `existsByReversalOf(Long)`.
- Produces: `StockBalance` getter(`itemId, warehouseId, storeId, onHand, allocated, inTransit, version`), `getAvailable() = onHand - allocated`.

- [ ] **Step 1:** 실패 테스트 `StockSchemaTest`(@IntegrationTest, JdbcTemplate + 픽스처로 매장·품목·창고 생성 후 SQL 직접):
  - `원장은_UPDATE_불가` — 원장 1행 INSERT 후 `update stock_ledger set qty=...` → `DataAccessException`, 메시지에 `stock_ledger is append-only`.
  - `원장은_DELETE_불가` — 같은 방식.
  - `잔액은_음수_불가` — `insert into stock_balance(..., on_hand) values (..., -1)` → 예외.
  - `같은_행을_두번_정정_불가` — reversal_of가 같은 두 행 INSERT → 두 번째 예외.
  - `초기재고_OPENING은_품목창고당_하나` — reason='OPENING' 두 행 → 두 번째 예외.
- [ ] **Step 2:** Run `./gradlew test --tests '*StockSchemaTest'` → FAIL (테이블 없음).
- [ ] **Step 3:** `V2__stock_core.sql`:
  - `stock_balance` — 스펙 9절 그대로 + `store_id` FK, `CHECK (on_hand >= 0 AND allocated >= 0 AND in_transit >= 0)`, `version BIGINT NOT NULL DEFAULT 0`, `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()`, 인덱스 `(store_id, warehouse_id)`.
  - `stock_ledger` — 스펙 9절 + `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`, `CHECK (qty <> 0)`, type/reason CHECK, `reversal_of` FK self.
  - `CREATE UNIQUE INDEX uk_ledger_reversal ON stock_ledger(reversal_of) WHERE reversal_of IS NOT NULL;`
  - `CREATE UNIQUE INDEX uk_ledger_opening ON stock_ledger(item_id, warehouse_id) WHERE reason = 'OPENING';`
  - 인덱스 `(item_id, warehouse_id, occurred_at)`, `(store_id, created_by, occurred_at)`.
  - 트리거 함수 `stock_ledger_append_only()` → `RAISE EXCEPTION 'stock_ledger is append-only'`, `BEFORE UPDATE OR DELETE ... FOR EACH ROW`.
  - `idempotency_record(store_id BIGINT NOT NULL, idem_key VARCHAR(100) NOT NULL, request_hash CHAR(64) NOT NULL, response_status INT, response_body TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(store_id, idem_key))`.
  - 엔티티 매핑(`ddl-auto=validate` 통과). `StockLedger`는 `BaseTimeEntity` 상속하지 않음(updated_at 없음) — `createdAt`은 `insertable=false, updatable=false`.
- [ ] **Step 4:** Run 같은 명령 → PASS, 이어서 `./gradlew test` 전체 PASS(validate).
- [ ] **Step 5:** CLAUDE.md(핵심 원칙에 "원장은 DB 트리거로 append-only") 갱신, Commit `feat: 재고 원장·잔액 스키마(V2)와 append-only 트리거`.

---

### Task 2: 락 전략 3종 + StockService + 재시도 실행기

**Files:**
- Create: `strategy/*`, `StockChange.java`, `BalanceSnapshot.java`, `StockService.java`, `StockCommandExecutor.java`
- Modify: `ErrorCode.java`, `application.yml`(`stock.lock-strategy: PESSIMISTIC`)
- Test: `domain/stock/StockServiceTestBase.java`(abstract) + `PessimisticStockServiceTest`, `ConditionalStockServiceTest`, `OptimisticStockServiceTest`(각각 `@TestPropertySource(properties="stock.lock-strategy=...")`), `StockCommandExecutorTest`

**Interfaces:**
- Produces: `record StockChange(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason, BigDecimal delta, Long reversalOf, Long memberId, String memo)`.
- Produces: `record BalanceSnapshot(BigDecimal onHand, BigDecimal allocated)` + `available()`.
- Produces: `interface StockLockStrategy { LockStrategyType type(); BalanceSnapshot apply(Long itemId, Long warehouseId, BigDecimal delta); }` — 부족 시 `BusinessException(INSUFFICIENT_STOCK)`, 낙관적 충돌 시 `OptimisticConflictException`(RuntimeException).
- Produces: `StockService.apply(StockChange): AppliedChange` (`record AppliedChange(StockLedger ledger, BalanceSnapshot balance)`), `@Transactional(propagation = MANDATORY)` — 호출자가 트랜잭션을 연다. `StockService.ensureBalance(Long storeId, Long itemId, Long warehouseId)` — `INSERT ... ON CONFLICT DO NOTHING`.
- Produces: `StockCommandExecutor.execute(Supplier<T>): T` — `TransactionTemplate`으로 감싸고 `OptimisticConflictException`이면 최대 10회 재시도(5~20ms × 시도횟수 랜덤 대기), 소진 시 `BusinessException(STOCK_CONFLICT)`. `long retryCount()` 누적 카운터(테스트·벤치마크용).
- 새 ErrorCode: `INSUFFICIENT_STOCK(409, "가용 재고가 부족합니다.")`, `STOCK_CONFLICT(409, "동시에 처리 중인 요청이 많습니다. 다시 시도해 주세요.")`.
- `StockService.apply`는 대상 검증을 하지 않는다(Task 4의 `StockMovementService`가 담당). 순서: `ensureBalance` → strategy.apply → 원장 save.

전략 SQL (본문 결정 사항):
- PESSIMISTIC: `SELECT on_hand, allocated FROM stock_balance WHERE item_id=? AND warehouse_id=? FOR UPDATE` → `onHand + delta - allocated < 0`이면 부족 → `UPDATE stock_balance SET on_hand = on_hand + ?, version = version + 1, updated_at = now() WHERE item_id=? AND warehouse_id=? RETURNING on_hand, allocated`.
- CONDITIONAL: `UPDATE ... SET on_hand = on_hand + ?, version = version + 1, updated_at = now() WHERE item_id=? AND warehouse_id=? AND on_hand + ? - allocated >= 0 RETURNING on_hand, allocated` → 결과 없으면 부족.
- OPTIMISTIC: `SELECT on_hand, allocated, version ...`(락 없음) → 부족 검사 → `UPDATE ... WHERE item_id=? AND warehouse_id=? AND version = ? RETURNING ...` → 결과 없으면 `OptimisticConflictException`.

- [ ] **Step 1: 실패 테스트** `StockServiceTestBase`(executor로 감싸 `apply` 호출, 픽스처 품목·창고는 리포지토리로 직접 저장):
  - `증가하면_잔액_행이_생기고_원장_1행` — +5 → onHand 5, 원장 qty 5, createdBy 기록.
  - `가용보다_많이_차감하면_INSUFFICIENT_STOCK_그리고_변화없음` — 5에서 −6 → 예외 코드, onHand 5, 원장 1행.
  - `정확히_가용만큼_차감하면_0` — 5에서 −5 → 0.
  - `소수_수량` — +2.5, −0.75 → 1.750.
  - 세 하위 클래스가 같은 테스트를 각 전략으로 실행. 각 클래스에 `설정한_전략이_선택된다` 추가(`StockService.strategyType()` 확인).
  - `StockCommandExecutorTest`: `낙관적_충돌이_계속되면_10회_후_STOCK_CONFLICT` — 항상 `OptimisticConflictException`을 던지는 Supplier → 시도 10회, `STOCK_CONFLICT`. `충돌_후_성공하면_결과_반환` — 2번 실패 후 성공 → 값 반환, retryCount 2 증가.
- [ ] **Step 2:** Run `./gradlew test --tests '*StockServiceTest' --tests '*StockCommandExecutorTest'` → FAIL.
- [ ] **Step 3:** 구현. 전략 선택은 `List<StockLockStrategy>` 주입 + `@Value("${stock.lock-strategy}") LockStrategyType`로 생성자에서 결정.
- [ ] **Step 4:** Run → PASS. 전체 `./gradlew test` PASS.
- [ ] **Step 5:** CLAUDE.md(구조: 재고 변경 단일 경로 설명) 갱신, Commit `feat: 재고 변경 단일 경로와 락 전략 3종`.

---

### Task 3: Idempotency-Key

**Files:**
- Create: `global/idempotency/IdempotencyService.java`
- Modify: `ErrorCode.java`
- Test: `global/idempotency/IdempotencyServiceTest.java`

**Interfaces:**
- Produces: `IdempotencyService.run(Long storeId, String key, String requestFingerprint, Class<T> responseType, Supplier<T> action): T` — 반드시 트랜잭션 안에서 호출(`MANDATORY`).
  1. key null/blank/100자 초과 → `IDEMPOTENCY_KEY_REQUIRED`(400).
  2. hash = SHA-256(fingerprint) hex.
  3. `INSERT INTO idempotency_record(store_id, idem_key, request_hash) VALUES (?,?,?) ON CONFLICT DO NOTHING` → 1행이면 action 실행 → `UPDATE ... SET response_status=201, response_body=?`(ObjectMapper JSON) → 반환.
  4. 0행이면 기존 행 SELECT → hash 다르면 `IDEMPOTENCY_KEY_REUSED`(422) → 같으면 body를 `responseType`으로 역직렬화해 반환(action 실행 안 함).
- 새 ErrorCode: `IDEMPOTENCY_KEY_REQUIRED(400)`, `IDEMPOTENCY_KEY_REUSED(422, "같은 Idempotency-Key로 다른 요청을 보냈습니다.")`.
- fingerprint 규칙(Task 4에서 사용): `"POST " + path + " " + objectMapper.writeValueAsString(requestDto)`.

- [ ] **Step 1: 실패 테스트** (TransactionTemplate으로 감싸 호출, 응답 타입은 테스트용 record):
  - `처음_요청은_action_실행_후_결과_저장`
  - `같은_키_같은_요청은_action_없이_저장된_결과` — 카운터로 action 1회만 확인.
  - `같은_키_다른_요청은_422`
  - `다른_매장은_같은_키를_따로_쓴다`
  - `action이_예외면_기록도_롤백되어_재시도_가능`
  - `키가_없거나_101자면_400`
- [ ] **Step 2:** Run `./gradlew test --tests '*IdempotencyServiceTest'` → FAIL. **Step 3:** 구현. **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: Idempotency-Key 처리`.

---

### Task 4: 초기재고·출고·고객반품·폐기 API

**Files:**
- Create: `StockMovementService.java`, `StockMovementController.java`, `dto/{OpeningRequest,IssueRequest,ReturnRequest,DisposalRequest,MovementResponse}.java`, `enum IssuePurpose { SALE, USAGE }`, `enum DisposalReason { EXPIRED, DAMAGED, OTHER }`
- Modify: `ErrorCode.java`, `TestFixtures.java`(`postWithKey(mvc, token, url, body, key, status)`, `openStock(mvc, token, itemId, warehouseId, qty)`)
- Test: `domain/stock/StockMovementIntegrationTest.java`

**Interfaces:**
- Consumes: `ItemService.get`, `WarehouseService.get`, `StockService.apply`, `StockCommandExecutor.execute`, `IdempotencyService.run`.
- Produces: `record MovementResponse(Long ledgerId, Long itemId, Long warehouseId, LedgerType type, BigDecimal qty, BigDecimal onHand, BigDecimal available)` — qty는 부호 포함.
- Produces: `StockMovementService.opening/issue/returnIn/dispose(LoginMember me, String idemKey, XxxRequest req): MovementResponse` — Task 7 동시성 테스트가 서비스 메서드를 직접 호출.
- API(모두 201, 헤더 `Idempotency-Key` 필수 — `@RequestHeader(value="Idempotency-Key", required=false)`로 받아 서비스가 검사):
  - `POST /api/stocks/opening` `{itemId, warehouseId, qty, memo?}` — OWNER·MANAGER. ADJUSTMENT/OPENING. 원장 존재 시 409 `OPENING_NOT_ALLOWED`(동시 요청은 부분 유니크 → `DataIntegrityViolation` → 409 CONFLICT도 허용).
  - `POST /api/issues` `{itemId, warehouseId, qty, purpose, memo?}` — ISSUE, reason=purpose.
  - `POST /api/returns` `{itemId, warehouseId, qty, memo}` — memo `@NotBlank`. RETURN_IN, reason null.
  - `POST /api/disposals` `{itemId, warehouseId, qty, reason, memo?}` — reason=OTHER면 memo 필수(400 `INVALID_INPUT`).
- 대상 검증(정정 제외 공통): `itemService.get`, `warehouseService.get`(404), 둘 중 비활성 → 409 `INACTIVE_TARGET`.
- 새 ErrorCode: `OPENING_NOT_ALLOWED(409)`, `INACTIVE_TARGET(409, "비활성 품목 또는 창고입니다.")`.

- [ ] **Step 1: 실패 테스트** `StockMovementIntegrationTest`:
  - `초기재고_후_출고_반품_폐기_잔액과_응답` — opening 10 → issue 3(SALE) → return 1 → dispose 2(EXPIRED) → 마지막 응답 onHand 6, available 6, 각 type·부호.
  - `초기재고는_원장이_있으면_409` — 반품 1 후 opening → `OPENING_NOT_ALLOWED`.
  - `초기재고_동시_2건은_하나만_성공` (Review Focus 2) — 서로 다른 키로 2스레드 동시 → 성공 1, 잔액은 한 번만 증가.
  - `staff는_출고_가능_초기재고는_403`
  - `가용_초과_출고는_409_INSUFFICIENT_STOCK`
  - `Idempotency_Key_없으면_400`, `같은_키_재요청은_같은_응답_원장_1행`
  - `다른_매장_품목이나_창고면_404`
  - `비활성_품목_출고는_409_INACTIVE_TARGET`
  - `qty_0_음수_소수4자리는_400`, `반품_memo_없으면_400`, `폐기_OTHER_memo_없으면_400`
- [ ] **Step 2:** Run `./gradlew test --tests '*StockMovementIntegrationTest'` → FAIL. **Step 3:** 구현(`executor.execute(() -> idempotency.run(..., () -> { 검증; stockService.apply(...); 응답 }))`). **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md(API 요약) 갱신, Commit `feat: 초기재고·출고·고객반품·폐기 API`.

---

### Task 5: 정정(역분개)

**Files:**
- Modify: `StockMovementService.java`(`reverse(LoginMember, String idemKey, Long ledgerId, ReverseRequest)`), `StockMovementController.java`, `ErrorCode.java`
- Create: `dto/ReverseRequest.java`(`memo?`)
- Test: `domain/stock/StockReversalIntegrationTest.java`

**Interfaces:**
- API: `POST /api/ledger/{id}/reverse` — OWNER·MANAGER, Idempotency-Key 필수, 201 `MovementResponse`.
- 규칙: `findByIdAndStoreId` 없으면 404 `LEDGER_NOT_FOUND`; 원래 행 `reversalOf != null` → 409 `CANNOT_REVERSE_CORRECTION`; `existsByReversalOf` → 409 `ALREADY_REVERSED`(동시 요청은 부분 유니크 → 409 CONFLICT); 새 행 = 같은 type, reason CORRECTION, qty = −원래 qty, reversalOf = 원래 id. 비활성 대상이어도 허용. 결과 가용 음수 → 409 `INSUFFICIENT_STOCK`.
- 새 ErrorCode: `LEDGER_NOT_FOUND(404)`, `ALREADY_REVERSED(409)`, `CANNOT_REVERSE_CORRECTION(409)`.

- [ ] **Step 1: 실패 테스트**:
  - `출고를_정정하면_재고가_돌아온다` — opening 10, issue 3, reverse(issue) → onHand 10, 새 행 type ISSUE, qty +3, reason CORRECTION.
  - `두번_정정은_409_ALREADY_REVERSED`, `정정_행은_정정_불가_409`
  - `동시에_두번_정정해도_정정_행은_1개` (Review Focus 3)
  - `반품_정정으로_가용이_음수가_되면_409` — return 1 후 issue 1 → reverse(return) → `INSUFFICIENT_STOCK`.
  - `staff는_403`, `다른_매장_원장은_404`
  - `비활성_품목도_정정은_가능`
- [ ] **Step 2:** Run `./gradlew test --tests '*StockReversalIntegrationTest'` → FAIL. **Step 3:** 구현. **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: 원장 정정(역분개)`.

---

### Task 6: 현재고·원장 조회

**Files:**
- Create: `StockQueryService.java`, `StockQueryController.java`, `StockBalanceRepositoryCustom/Impl.java`, `StockLedgerRepositoryCustom/Impl.java`, `dto/{StockSearchCondition,StockRow,LedgerSearchCondition,LedgerRow}.java`
- Modify: `StockPolicyService.upsert` — 정책 저장 후 `stockService.ensureBalance(storeId, itemId, warehouseId)` 호출(Review Focus 1).
- Test: `domain/stock/StockQueryIntegrationTest.java`

**Interfaces:**
- `GET /api/stocks?warehouseId=&belowSafety=&keyword=&page=&size=` → `PageResponse<StockRow>`; `record StockRow(Long itemId, String sku, String itemName, String unit, Long warehouseId, String warehouseName, BigDecimal onHand, BigDecimal allocated, BigDecimal available, BigDecimal inTransit, BigDecimal safetyStock /*nullable*/)`. 쿼리: stock_balance b join item, join warehouse, left join stock_policy(같은 item·warehouse), where b.storeId = 로그인 매장. belowSafety=true → `p.safetyStock is not null and b.onHand - b.allocated < p.safetyStock`. keyword는 SKU·이름 부분일치(대소문자 무시). 정렬 sku, warehouseName.
- `GET /api/stocks/{itemId}/ledger?warehouseId=&from=&to=&memberId=&page=&size=` → `PageResponse<LedgerRow>`; `record LedgerRow(Long id, Instant occurredAt, Long warehouseId, String warehouseName, LedgerType type, LedgerReason reason, BigDecimal qty, String memo, Long createdById, String createdByName, Long reversalOf, boolean reversed)`. 품목은 `itemService.get`으로 매장 검증(404). from/to는 `LocalDate`, `from 00:00 KST` 이상 `to+1일 00:00 KST` 미만. `reversed` = 이 행을 가리키는 정정 행 존재(서브쿼리 exists). 정렬 occurredAt desc, id desc. `@PageableDefault(size = 50)`.

- [ ] **Step 1: 실패 테스트**:
  - `현재고_목록_창고_필터와_가용` 
  - `정책만_있고_재고_0인_품목도_미달_목록에_나온다` (Review Focus 1)
  - `belowSafety는_가용이_안전재고_미만만`
  - `다른_매장_재고는_안_보인다`
  - `원장_이력_최신순과_처리자_이름` — 사장이 opening, 직원이 issue → 최신 행 createdByName = 직원 이름.
  - `원장_처리자_필터` — `memberId=직원` → 직원 행만.
  - `원장_기간_필터는_to_당일_포함` (Review Focus 5) — 오늘 기록, `from=to=오늘(KST)` → 포함, `to=어제` → 제외.
  - `정정된_행은_reversed_true`
  - `다른_매장_품목_원장은_404`
- [ ] **Step 2:** Run `./gradlew test --tests '*StockQueryIntegrationTest'` → FAIL. **Step 3:** 구현(Querydsl, 엔티티 간 `on` 조인). **Step 4:** Run → PASS, 전체 PASS.
- [ ] **Step 5:** CLAUDE.md(API 요약) 갱신, Commit `feat: 현재고·원장 이력 조회`.

---

### Task 7: 동시성 비교 테스트 + 결과 문서 + 기본 전략 결정

**Files:**
- Create: `domain/stock/concurrency/StockConcurrencyTestBase.java`(abstract), `PessimisticConcurrencyTest`, `ConditionalConcurrencyTest`, `OptimisticConcurrencyTest`(각 `@TestPropertySource`), `docs/benchmarks/2026-12-stock-lock-comparison.md`
- Modify: `application.yml`(기본 전략 확정값), `CLAUDE.md`

**Interfaces:**
- Consumes: `StockMovementService.opening/issue/returnIn`, `StockCommandExecutor.retryCount()`, `JdbcTemplate`.
- 각 시나리오는 `ExecutorService`(32 스레드) + `CountDownLatch`로 동시 시작, 매 요청 고유 Idempotency-Key(시나리오 3 제외). 소요 시간(ms), 성공/실패 수, retryCount 증가분을 `System.out.printf("[BENCH] %s %s success=%d fail=%d onHand=%s elapsedMs=%d retries=%d%n", ...)`로 출력.

- [ ] **Step 1: 테스트 작성** (기능은 이미 있음 — 이 태스크의 RED는 "검증 장치가 실제로 실패를 잡는가"로 확인):
  - `동시_출고_100건_재고_50` — 성공 50, `INSUFFICIENT_STOCK` 50(그 외 예외 0), onHand 0, ISSUE 행 50, `SUM(qty)` = onHand.
  - `출고_60과_반품_40_동시` — 시작 100 → onHand 80, SUM = onHand.
  - `같은_키_10건_동시` — 원장 ISSUE 1행, 10개 응답 ledgerId 모두 동일.
- [ ] **Step 2: 검증 장치 확인** — PESSIMISTIC 구현에서 `FOR UPDATE`를 임시로 지우고 `PessimisticConcurrencyTest` 실행 → 실패(초과 차감 또는 CHECK 위반)를 확인한 뒤 원복. 결과를 문서의 "검증 방법"에 한 줄로 기록.
- [ ] **Step 3:** Run `./gradlew test --tests '*ConcurrencyTest'` → 세 클래스 모두 PASS. `[BENCH]` 줄을 3회 실행해 수집.
- [ ] **Step 4:** `docs/benchmarks/2026-12-stock-lock-comparison.md` — 환경(로컬 Windows, Docker Desktop, Testcontainers PG 17, Hikari 10, 32 스레드), 시나리오별 표(방식 × 성공/실패/최종재고/소요ms 3회 중앙값/재시도), 해석, **선택한 기본값과 이유**. `application.yml`의 `stock.lock-strategy`를 그 값으로.
- [ ] **Step 5:** 전체 `./gradlew clean test` PASS. CLAUDE.md(결정 기록: 기본 전략, 진행 상황 2단계 완료) 갱신, Commit `test: 동시 출고 락 전략 비교와 기본값 결정`.
