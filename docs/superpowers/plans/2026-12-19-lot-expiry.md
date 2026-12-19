# 8단계 로트·유통기한 1단계 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 유통기한 관리 품목의 재고를 (품목, 창고, 유통기한) 로트로 기록하고, 출고는 지나지 않은 로트를 빠른 순으로 자동 차감, 폐기는 로트 지정, 홈·현재고에 지남·임박을 보여 준다.

**Architecture:** V8에서 `item.lot_tracked`, `stock_lot`, `stock_ledger.lot_id`를 더한다. 수량 변경의 유일한 경로 `StockService.applyOne`이 잔액 변경 뒤 새 `LotAllocator`로 로트 행을 잠그고 나눠 차감·증가하며, 로트마다 원장 한 행을 남긴다. 이동·실사는 관리 품목에 409로 막는다.

**Tech Stack:** Spring Boot 3.5 / Java 21 / JdbcTemplate·Querydsl / Flyway / Testcontainers PG · React 19 + TS + Tailwind 4

**Spec:** `docs/superpowers/specs/2026-12-19-lot-expiry-design.md`

## Global Constraints

- 응답·문서·커밋 한국어, 커밋 끝 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 스키마는 새 파일 `V8__lot_expiry.sql`만(기존 마이그레이션 수정 금지). JPA `ddl-auto=validate`
- 수량을 바꾸는 SQL은 `StockService`(+ 그 안에서만 쓰는 `LotAllocator`)와 락 전략에만
- 날짜는 KST(`Asia/Seoul`). 지남 = `expires_on < 오늘`, 임박 = `오늘 ≤ expires_on ≤ 오늘+3`
- 새 에러: `LOT_NOT_FOUND`(404 "로트를 찾을 수 없습니다."), `EXPIRY_REQUIRED`(400 "유통기한 관리 품목은 유통기한이 필요합니다."), `EXPIRED_STOCK_ONLY`(409 "유통기한 지난 재고만 있습니다. 폐기해 주세요."), `LOT_NOT_SUPPORTED`(409 "유통기한 관리 품목은 아직 이 기능을 쓸 수 없습니다."), `LOT_TRACKING_LOCKED`(409 "재고가 남아 있어 유통기한 관리를 바꿀 수 없습니다.")
- 테스트는 `@IntegrationTest`, 헬퍼는 `TestFixtures`. 프론트 의존성 추가 금지, 재고 POST는 `useKeyedPost`
- 백엔드 `cd backend && ./gradlew test` · 프론트 `cd frontend && npm run build && npm run check`

## Review Focus

1. 세 락 전략(PESSIMISTIC·CONDITIONAL·OPTIMISTIC 재시도) 모두에서 로트 차감이 잔액과 같은 트랜잭션에 묶여, 재시도·롤백 뒤에도 로트 합계 = 잔액 — Task 2 `동시_출고_로트_합계_유지`(전략별 서브클래스)
2. 출고에서 잔액은 충분하지만 지나지 않은 로트가 모자람 → 잔액까지 롤백, 409 `EXPIRED_STOCK_ONLY` — Task 2 `지난_로트만_있으면_출고_409_잔액_그대로`
3. 정정이 나눠진 원장 중 한 행만 되돌림 → 그 로트만 복구 — Task 2 `정정은_원래_로트로`
4. 표시를 켜기 전 실사 줄이 남은 채로 확정 → 409, 아무것도 안 바뀜 — Task 3 `표시_켜기_전_실사_줄은_확정_409`
5. 오늘 경계(어제·오늘·+3·+4일) 상태 분류가 서버와 화면에서 같음 — Task 4 `만료_임박_경계`, Task 5 check `expiryStatus`

---

### Task 1: 스키마와 "유통기한 관리" 표시

**Files:**
- Create: `backend/src/main/resources/db/migration/V8__lot_expiry.sql` (설계 문서 "데이터" 절 SQL 그대로)
- Create: `backend/src/main/java/com/stockledger/domain/stock/StockLot.java` (`@Immutable` 조회 전용 엔티티, 기존 `StockBalance`처럼)
- Modify: `domain/item/Item.java`(`lotTracked`), `ItemCreateRequest`·`ItemUpdateRequest`(`Boolean lotTracked`, null=변경 없음)·`ItemResponse`(`boolean lotTracked`), `ItemService.update`, `domain/stock/StockLedger.java`(`Long lotId` 컬럼), `global/exception/ErrorCode.java`(새 에러 5개)
- Test: `backend/src/test/java/com/stockledger/domain/item/ItemLotTrackingIntegrationTest.java`

**Interfaces:**
- Produces: `Item.isLotTracked()`, `ItemResponse.lotTracked`, `StockLedger.getLotId()`, 에러 코드 5개
- `StockLedger` 생성자에 `Long lotId`를 마지막 인자로 추가(기존 호출은 `StockService.applyOne` 한 곳)

- [ ] **Step 1: 실패 테스트**
  - `생성할_때_유통기한_관리_켜기`: POST `/api/items` `lotTracked:true` → 201, 응답 `lotTracked == true`
  - `재고_없으면_표시_바꾸기_가능`: PATCH `{lotTracked:true}` → 200
  - `재고_있으면_표시_바꾸기_409`: `openStock` 후 PATCH → 409 `LOT_TRACKING_LOCKED`
  - `이름만_바꾸면_재고_있어도_됨`: `openStock` 후 PATCH `{name:"새이름"}` → 200
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*ItemLotTrackingIntegrationTest"` → FAIL
- [ ] **Step 3: 구현** — `ItemService.update`: `lotTracked`가 와서 현재 값과 다르면 `SELECT EXISTS(SELECT 1 FROM stock_balance WHERE item_id=? AND (on_hand<>0 OR allocated<>0 OR in_transit<>0))`이 참이면 409
- [ ] **Step 4: 통과 확인** — `./gradlew test` 전체 PASS(스키마 validate 포함)
- [ ] **Step 5: 커밋** — `feat: 로트 스키마와 유통기한 관리 표시`

### Task 2: 로트 차감·증가 (재고 변경 경로)

**Files:**
- Create: `domain/stock/LotAllocator.java` (`@Component`, JdbcTemplate, `propagation=MANDATORY` 메서드만)
- Modify: `StockChange.java`(필드 `LocalDate expiresOn`, `Long lotId` 추가 + 기존 생성자 유지), `AppliedChange.java`, `StockService.java`, `dto/MovementResponse.java`, `StockMovementService.java`, DTO `OpeningRequest`·`ReturnRequest`·`DisposalRequest`·`BatchLine`
- Test: `backend/src/test/java/com/stockledger/domain/stock/StockLotIntegrationTest.java` + 전략별 서브클래스 `StockLotConditionalTest`·`StockLotOptimisticTest`(`@TestPropertySource(properties="stock.lock-strategy=…")`, 동시성 테스트만 상속)

**Interfaces:**
- Produces:
  - `record AppliedChange(List<StockLedger> ledgers, BalanceSnapshot balance)` + `StockLedger ledger()`(첫 행 또는 null) — 기존 호출부 그대로 동작
  - `record LotPart(Long lotId, LocalDate expiresOn, BigDecimal qty)`, `MovementResponse`에 `List<LotPart> lots`(비관리 품목은 빈 목록) 마지막 필드로 추가, `ledgerId`는 첫 행
  - `LotAllocator.increase(Long storeId, Long itemId, Long warehouseId, LocalDate expiresOn, BigDecimal qty): LotPart`
  - `LotAllocator.decrease(Long itemId, Long warehouseId, Long lotId /*nullable*/, BigDecimal qty, boolean skipExpired, LocalDate today): List<LotPart>`
  - DTO: `OpeningRequest`·`ReturnRequest`에 `LocalDate expiresOn`(선택), `DisposalRequest`에 `Long lotId`(선택), `BatchLine`에 `LocalDate expiresOn`, `Long lotId`(둘 다 선택)
- 오늘: `StockService`가 `LocalDate.now(ZoneId.of("Asia/Seoul"))`

- [ ] **Step 1: 실패 테스트** (`StockLotIntegrationTest`, 관리 품목 X·비관리 품목 Y, 창고 1개. 지난 로트는 과거 날짜로 반품·초기재고해 만든다 — 들어올 때 과거 날짜 허용)
  - `초기재고_날짜_없으면_400`(code `EXPIRY_REQUIRED`), `비관리_품목에_날짜_주면_400`(`INVALID_INPUT`)
  - `반품_두_날짜_로트_2개`: 반품 12-25 3개, 12-30 2개 → `stock_lot` 2행, 합계 5 = 잔액
  - `출고가_두_로트에_걸침`: 위 상태에서 출고 4 → 201, `lots` = [(12-25, -3), (12-30, -1)], ISSUE 원장 2행(각 lot_id), 응답 `ledgerId` = 첫 행
  - `지난_로트_건너뛰고_출고`: 어제 날짜 2, 다음 달 3 → 출고 2 → 다음 달 로트에서만 빠짐
  - `지난_로트만_있으면_출고_409_잔액_그대로`: 어제 날짜 5만 → 출고 1 → 409 `EXPIRED_STOCK_ONLY`, 잔액 5, 로트 5, 원장 ISSUE 0
  - `폐기_로트_지정`: 두 로트 중 늦은 로트 id로 폐기 1 → 그 로트만 -1
  - `폐기_자동은_지난_로트부터`: 어제 2, 다음 달 3 → 폐기 3 → 어제 0, 다음 달 2
  - `남의_로트_id면_404`(다른 품목의 로트 id) — `LOT_NOT_FOUND`
  - `출고에_로트_지정하면_400`
  - `정정은_원래_로트로`: 두 로트에 걸친 출고의 두 번째 원장 행을 정정 → 그 로트만 복구, 합계 = 잔액
  - `일괄_폐기_같은_품목_다른_로트_허용`·`일괄_폐기_같은_로트_두_번은_400`
  - `일괄_출고_한_줄이_지난_재고뿐이면_전부_롤백`
  - `동시_출고_로트_합계_유지`: 로트 3개(각 100), 스레드 4개 × 25회 출고 1 → 모두 201, 로트 합계 = 잔액 = 200, 빠른 로트부터 소진(첫 로트 0)
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*StockLot*"` → FAIL
- [ ] **Step 3: 구현**
  - `applyOne`: 잔액 전략 적용 후, 품목이 관리 품목이면(`SELECT lot_tracked FROM item WHERE id=?`) 로트 처리, 아니면 `expiresOn`·`lotId`가 있으면 400. 증가: `expiresOn` 없으면 400 `EXPIRY_REQUIRED`, `lotId`가 오면 400. 감소: `expiresOn`이 오면 400, `type==ISSUE && lotId!=null`이면 400, `skipExpired = type==ISSUE`. 정정(`reversalOf`)은 원래 행의 `lot_id`를 `StockMovementService.reverse`가 `lotId`(감소) 또는 그 로트의 `expires_on`(증가)으로 채워 보낸다
  - 원장: `LotPart`마다 한 행(qty 부호 = 변경 방향), 비관리 품목은 지금처럼 한 행(`lot_id` null)
  - `LotAllocator.decrease`(자동): `SELECT id, expires_on, on_hand FROM stock_lot WHERE item_id=? AND warehouse_id=? AND on_hand>0 [AND expires_on>=?] ORDER BY expires_on, id FOR UPDATE` → 앞에서부터 나눠 `UPDATE stock_lot SET on_hand=on_hand-?, updated_at=now() WHERE id=?`. 모자라면: 지난 로트 포함 합으로는 충분하면 `EXPIRED_STOCK_ONLY`, 아니면 `INSUFFICIENT_STOCK`. 지정: 그 id가 같은 (품목, 창고)가 아니면 404, `FOR UPDATE` 후 모자라면 `INSUFFICIENT_STOCK`
  - `increase`: `INSERT … ON CONFLICT (item_id, warehouse_id, expires_on) DO NOTHING` → `SELECT … FOR UPDATE` → `UPDATE … +qty`
  - 일괄 중복 검사(`StockMovementService.applyBatch`): 키를 `(itemId, lotId)`로. `lotId`가 null인 같은 품목 두 줄, 같은 `(itemId, lotId)` 두 줄은 400
  - `InsufficientStockException`은 로트 단계에서도 품목 id로 던져, 일괄 메시지의 품목 이름이 유지되게
- [ ] **Step 4: 통과 확인** — `./gradlew test` 전체 PASS(기존 372 + 새 테스트)
- [ ] **Step 5: 커밋** — `feat: 로트 단위 차감·증가(유통기한 빠른 순, 지난 로트 출고 금지)`

### Task 3: 입고·공급처 반품, 이동·실사 막기

**Files:**
- Modify: `domain/purchase/dto/ReceiptLineRequest.java`(`LocalDate expiresOn` 선택), `PurchaseReceivingService.java`, `domain/transfer/TransferService.java`(`request`), `domain/count/StockCountService.java`(`putLine`, `complete`)
- Test: `backend/src/test/java/com/stockledger/domain/purchase/ReceiptLotIntegrationTest.java`, `backend/src/test/java/com/stockledger/domain/stock/LotUnsupportedIntegrationTest.java`

**Interfaces:**
- Consumes: Task 2 `StockChange`의 `expiresOn`
- Produces: 입고 응답의 각 줄 원장은 `lot_id`를 가짐

- [ ] **Step 1: 실패 테스트**
  - `입고_날짜_다르게_같은_줄_두_번`: 발주 10 확정 → receipts `[{lineId,qty:6,expiresOn:A},{lineId,qty:4,expiresOn:B}]` → 201, 로트 2개, 줄 받은 수량 10
  - `관리_품목_입고_날짜_없으면_400`(`EXPIRY_REQUIRED`), 아무것도 안 바뀜(줄 받은 수량 0)
  - `공급처_반품은_빠른_로트부터`(지난 로트 포함)
  - `관리_품목_이동_요청_409`(`LOT_NOT_SUPPORTED`), `비관리_품목_이동은_그대로`
  - `관리_품목_실사_줄_입력_409`
  - `표시_켜기_전_실사_줄은_확정_409`: 재고 0인 품목으로 실사 줄 입력(센 수량 3) → 품목 표시 켜기 → 확정 → 409 `LOT_NOT_SUPPORTED`, 잔액·원장 그대로
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*ReceiptLotIntegrationTest" --tests "*LotUnsupportedIntegrationTest"` → FAIL
- [ ] **Step 3: 구현** — 입고 줄의 `expiresOn`을 `StockChange`로 전달. 이동 요청: 줄 품목 일괄 조회 후 관리 품목이 있으면 409. 실사 `putLine`: 품목이 관리 품목이면 409. `complete`: 차이 ≠ 0인 줄 중 관리 품목이 있으면 확정 전에 409
- [ ] **Step 4: 통과 확인** — `./gradlew test` PASS
- [ ] **Step 5: 커밋** — `feat: 입고 유통기한, 공급처 반품 로트 차감, 관리 품목 이동·실사 막기`

### Task 4: 조회 API와 정합성 검사

**Files:**
- Create: `domain/stock/LotQueryService.java`, `domain/stock/dto/LotRow.java`, `domain/stock/dto/ExpiringLotRow.java`, 컨트롤러 메서드는 `StockQueryController`에
- Modify: `dto/StockRow.java`(+ `boolean lotTracked, LocalDate nextExpiresOn, BigDecimal expiredQty`), `StockBalanceRepositoryImpl`, `StockQueryService.recentItems` SQL(같은 필드), `dto/LedgerRow.java`(+ `LocalDate expiresOn`), `StockLedgerRepositoryImpl`, `domain/report/LedgerReconcileService.java`, `domain/report/dto/LedgerMismatch.java`
- Test: `backend/src/test/java/com/stockledger/domain/stock/LotQueryIntegrationTest.java`, 기존 정합성 테스트 파일에 케이스 추가(`grep -rl ledgerReconcileJob backend/src/test`로 찾기)

**Interfaces:**
- Produces (HTTP):
  - `GET /api/stocks/{itemId}/lots?warehouseId=` → `[{lotId, expiresOn, onHand, status}]` (status `EXPIRED|SOON|OK`), 다른 매장 품목·창고 404
  - `GET /api/lots/expiring?warehouseId=`(선택) → `[{lotId, itemId, itemName, sku, unit, warehouseId, warehouseName, expiresOn, onHand, status}]` 지남+임박, 유통기한·품목명 순, 최대 50
  - `StockRow`·`LedgerRow` 새 필드(설계 "조회 API")
- `LotQueryService.expiring(Long storeId, Long warehouseId, LocalDate today)` package-private 오버로드(테스트용)
- `LedgerMismatch`에 `String kind`(`BALANCE`·`LOT_SUM`·`LOT_LEDGER`) 추가

- [ ] **Step 1: 실패 테스트**
  - `만료_임박_경계`: 로트 어제·오늘·+3·+4일 → `expiring(today)` = [어제 EXPIRED, 오늘 SOON, +3 SOON], +4 없음
  - `품목_로트_목록_0인_로트_제외`
  - `현재고_행에_가장_빠른_유통기한과_지난_수량`
  - `원장_행에_유통기한`
  - `다른_매장_창고_404`
  - 정합성: 테스트에서 `UPDATE stock_lot SET on_hand=on_hand+1`(직접 SQL) 후 `mismatches` 결과에 `LOT_SUM`과 `LOT_LEDGER`, 정상 상태는 빈 목록
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*LotQueryIntegrationTest"` → FAIL
- [ ] **Step 3: 구현** — 상태 분류는 SQL `CASE`(오늘 파라미터). `StockRow` 새 필드는 Querydsl 서브쿼리(`JPAExpressions`) 또는 lateral 없이 `stock_lot` 집계 left join. 정합성은 기존 쿼리 결과에 두 쿼리 결과를 합친다: (관리 품목의 로트 합 ≠ 잔액), (lot_id별 원장 합 ≠ 로트 on_hand)
- [ ] **Step 4: 통과 확인** — `./gradlew test` PASS
- [ ] **Step 5: 커밋** — `feat: 로트·유통기한 조회와 정합성 검사`

### Task 5: 화면

**Files:**
- Modify: `frontend/src/lib/types.ts`, `frontend/src/lib/format.ts`(`expiryStatus`, `expiryLabel`), `frontend/src/lib/cart.ts`(`CartLine`에 `expiresOn?: string`, `lotId?: number`, `lotTracked?: boolean`; `lineError`가 관리 품목 반품의 빈 날짜를 오류로; `toBatchLines`가 두 필드 포함), `frontend/checks/lib.check.ts`
- Modify: `pages/master/MasterPages.tsx`(품목 폼 토글), `pages/purchase/ReceivingPages.tsx`(날짜 칸·"날짜 하나 더"), `pages/stock/OpeningPage.tsx`(날짜 칸), `pages/stock/MovementPage.tsx`(반품 날짜, 폐기 로트 고르기, 출고 가장 빠른 유통기한·`EXPIRED_STOCK_ONLY` 안내 링크), `pages/HomePage.tsx`(유통기한 카드), `pages/stock/StocksPage.tsx`(배지), `pages/stock/LedgerPage.tsx`(날짜 칸)

**Interfaces:**
- Consumes: Task 2·3·4 API
- Produces (`format.ts`): `expiryStatus(expiresOn: string, today: string): 'EXPIRED' | 'SOON' | 'OK'`(서버와 같은 경계), `expiryLabel(expiresOn: string, today: string): string`(지남 "지남 12/18", 임박 "D-2 12/21", 그 밖 "12/30"), `todayKst(): string`(yyyy-MM-dd)

- [ ] **Step 1: 실패 check** — `expiryStatus`·`expiryLabel` 경계(어제·오늘·+3·+4), `lineError` 관리 품목 반품 날짜 빈칸 → 메시지, `toBatchLines`가 `expiresOn`·`lotId` 전달(없으면 키 생략)
- [ ] **Step 2: 실패 확인** — `npm run check` → FAIL
- [ ] **Step 3: 구현** — 날짜 입력은 `<input type="date">`(기존 `Input`). 상태 색은 글자와 함께(`Badge`: 지남 danger "지남", 임박 warn "D-n"). 폐기 로트 고르기는 줄 아래 `Select`(기본 "자동: 빠른 순", `GET /stocks/{itemId}/lots`). 홈 카드는 `GET /lots/expiring`(직원은 작업 창고, 관리자는 전체), 줄을 누르면 `/move/disposal`로 `state.picked` + `lotId`
- [ ] **Step 4: 확인** — `npm run build && npm run check` PASS. 브라우저(시연 데이터 + 관리 품목 하나를 켜서): 입고 날짜 두 개 나눠 받기 → 현재고 배지, 출고가 빠른 로트부터(원장 날짜 칸), 지난 로트만 남긴 뒤 출고 → 안내와 폐기 링크, 홈 카드에서 폐기로 이동해 로트 선택된 채 처리, 품목 표시 잠김 안내
- [ ] **Step 5: 커밋** — `feat: 로트·유통기한 화면`

### Task 6: 문서

- [ ] **Step 1** — `CLAUDE.md`: 진행 상황(8단계 항목·테스트 수·브라우저 확인 결과), 결정 기록 2026-12-19 줄, API 요약에 로트 절(경로·에러·규칙), "재고 변경 경로"에 로트 처리 한 단락, 정합성 배치 설명, 2단계로 미룬 것
- [ ] **Step 2: 커밋** — `docs: 8단계 로트·유통기한 반영`
