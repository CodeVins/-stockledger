# 4-1단계 월별 수불부 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 월 단위 수량 수불부(조회 API·CSV)를 만든다. 월 마감 스냅샷 배치, 원장·잔액 정합성 배치, 실시간 집계 대비 스냅샷 성능 비교를 함께 만든다.

**Architecture:**
- 새 도메인 `domain/report/`를 만든다.
  - 집계 SQL은 JdbcTemplate 한 클래스(`MonthlyStockQuery`)에 둔다.
  - 기초를 스냅샷에서 읽을지 원장 합계에서 읽을지는 서비스가 고른다.
- 배치 두 개는 기존 `BatchConfig` 관례를 따른다: 매장 단위 chunk 1, `runDate` 파라미터, skip.
- 성능 비교는 `BENCH=1`일 때만 도는 테스트다.

**Tech Stack:** Spring Boot 3.5, JdbcTemplate, Spring Batch 5.2, PostgreSQL 17(Testcontainers)

**Spec:** `docs/superpowers/specs/2026-12-08-monthly-report-design.md`

## Global Constraints

- 수량만 다룬다. 금액·단가 컬럼이나 계산은 넣지 않는다.
- 월 경계는 KST다(`PurchaseOrderService.KST`). 구간은 `[그달 1일 00:00, 다음 달 1일 00:00)`인 반열린 구간이다.
- 테넌트 격리: storeId는 JWT에서만 받는다. 모든 SQL에 `store_id = ?`를 넣는다. 다른 매장 창고는 404 `WAREHOUSE_NOT_FOUND`다(`WarehouseService.get` 재사용).
- 스키마 변경은 새 Flyway 파일로만 한다(V5, 필요하면 V6). 기존 마이그레이션은 수정하지 않는다.
- 테스트는 Testcontainers PostgreSQL로만 돌린다. 배치 테스트는 DB를 공유하므로 `BatchTestSupport.uniqueDate()`를 쓰고, 자기 매장 데이터만 검증한다.
- 원장은 INSERT만 가능하다(UPDATE·DELETE는 트리거가 막는다). 과거 달 데이터는 테스트에서 `stock_ledger`에 `occurred_at`을 지정해 직접 INSERT해 만든다.
- 커밋 메시지 끝: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 작업마다 CLAUDE.md의 해당 절과 진행 상황을 같은 커밋에서 갱신한다.

## Review Focus

1. **지난달 기록을 이번 달에 정정한 경우**: 이번 달 해당 유형 열이 순합계로 줄어들어야 한다. 기말 = 원장 합계여야 한다. → Task 2 `지난달_기록을_이번달에_정정하면_유형열이_순합계`
2. **이번 달에 출발하고 다음 달에 도착한 이동**:
   - 이번 달: 출발 창고는 이동출고, 도착 창고는 기말 이동중으로 보여야 한다.
   - 다음 달: 도착 창고에 이동입고로 보여야 한다.
   - → Task 2 `월을_넘긴_이동은_기말_이동중으로`
3. **1일 00:00 KST 정각 기록**: 새 달에 속해야 한다. → Task 2 `월경계_정각_기록은_새달`
4. **CSV 텍스트 칸 처리**:
   - 품목명에 쉼표·따옴표·줄바꿈이 있으면 RFC 4180으로 따옴표 처리해야 한다.
   - `=`로 시작하면 앞에 `'`를 붙여야 한다.
   - → Task 3 `특수문자_품목명은_따옴표_처리`, `수식으로_시작하는_칸은_작은따옴표`
5. **전월 스냅샷이 있는 달에 처음 생긴 (품목, 창고)**: 스냅샷 행이 없어도 기초는 0이어야 한다(원장 대체 계산 아님). 또 스냅샷 경로와 원장 경로의 결과가 같아야 한다. → Task 2 `스냅샷_유무와_무관하게_같은_결과`

## 파일 구조

```
backend/src/main/resources/db/migration/V5__monthly_snapshot.sql
backend/src/main/java/com/stockledger/domain/report/
  MonthlyStockQuery.java        # JdbcTemplate 집계 SQL 전부
  MonthlyCloseService.java      # close(storeId, YearMonth): int
  MonthlyStockReportService.java# report(storeId, YearMonth, Long warehouseId): List<MonthlyStockRow>
  MonthlyStockCsv.java          # toCsv(List<MonthlyStockRow>): byte[]
  LedgerReconcileService.java   # mismatches(storeId): List<LedgerMismatch>
  ReportController.java
  dto/MonthlyStockRow.java, dto/LedgerMismatch.java
backend/src/main/java/com/stockledger/global/batch/BatchConfig.java, BatchScheduler.java  (수정)
backend/src/test/java/com/stockledger/domain/report/
  MonthlyCloseServiceTest, MonthlyStockReportTest, MonthlyStockCsvTest, LedgerReconcileServiceTest,
  MonthlyReportBenchmarkTest
backend/src/test/java/com/stockledger/global/batch/MonthlyCloseJobTest, LedgerReconcileJobTest
docs/benchmarks/2026-12-monthly-report.md
```

---

### Task 1: 월 마감 스냅샷 (V5 + MonthlyCloseService)

**Files:**
- Create: `V5__monthly_snapshot.sql`, `domain/report/MonthlyStockQuery.java`, `domain/report/MonthlyCloseService.java`
- Test: `domain/report/MonthlyCloseServiceTest.java`

**Interfaces:**
- Produces
  - `MonthlyStockQuery.monthStart(YearMonth m): Instant` (static): `m.atDay(1).atStartOfDay(KST).toInstant()`
  - `MonthlyStockQuery.closeMonth(Long storeId, YearMonth m): int`: 삽입 행 수
  - `MonthlyCloseService.close(Long storeId, YearMonth m): int`: `@Transactional`, 위 호출

- [ ] **Step 1: V5 작성**
  - 테이블 `monthly_stock_snapshot`
    - `store_id BIGINT NOT NULL REFERENCES store(id)`
    - `item_id BIGINT NOT NULL REFERENCES item(id)`
    - `warehouse_id BIGINT NOT NULL REFERENCES warehouse(id)`
    - `month DATE NOT NULL CHECK (EXTRACT(DAY FROM month) = 1)`
    - `closing_qty NUMERIC(12,3) NOT NULL`
    - `created_at TIMESTAMPTZ NOT NULL DEFAULT now()`
    - `PRIMARY KEY (item_id, warehouse_id, month)`
  - 인덱스: `(store_id, month)`

- [ ] **Step 2: 실패하는 테스트 작성** (`@IntegrationTest`)
  - 도우미 `insertLedger(storeId, itemId, whId, type, reason, qty, Instant occurredAt)`
    - `stock_ledger`에 직접 INSERT한다. `created_by`는 owner memberId다.
    - 컬럼은 V2를 보고 맞춘다.
  - `마감하면_경계_이전_원장합이_closing`
    - 원장: 2026-10-05 +10 RECEIPT, 2026-10-20 −3 ISSUE, 2026-11-01 00:00 KST −1 ISSUE
    - `close(store, 2026-10)` 반환값 1, `closing_qty = 7`, `month = 2026-10-01`
  - `다시_마감해도_그대로`: 두 번째 close가 0을 반환하고 값이 같다.
  - `원장합_0이어도_행이_생긴다`: +5, −5 → closing 0인 행 1개
  - `다른_매장_원장은_섞이지_않는다`: 다른 매장 원장이 있어도 자기 매장 행만 생긴다.

- [ ] **Step 3: 실패 확인**
  - Run: `./gradlew test --tests '*MonthlyCloseServiceTest'`
  - Expected: 컴파일 실패(클래스 없음)

- [ ] **Step 4: 구현**
  - `closeMonth`는 한 SQL이다:
    ```sql
    INSERT INTO monthly_stock_snapshot(store_id, item_id, warehouse_id, month, closing_qty)
    SELECT store_id, item_id, warehouse_id, ?, SUM(qty) FROM stock_ledger
    WHERE store_id = ? AND occurred_at < ?
    GROUP BY store_id, item_id, warehouse_id
    ON CONFLICT DO NOTHING
    ```
  - 경계 = `monthStart(m.plusMonths(1))`

- [ ] **Step 5: 통과 확인 후 전체 `./gradlew test`**
  - Expected: BUILD SUCCESSFUL

- [ ] **Step 6: 커밋** `feat: 월 마감 스냅샷(V5)`
  - CLAUDE.md 진행 상황: "4-1 구현 중(브랜치 feature/monthly-report): 스냅샷"

### Task 2: 수불부 조회 (서비스 + JSON API)

**Files:**
- Create: `dto/MonthlyStockRow.java`, `MonthlyStockReportService.java`, `ReportController.java`
- Modify: `MonthlyStockQuery.java`
- Test: `MonthlyStockReportTest.java`

**Interfaces:**
- Consumes: Task 1 `MonthlyStockQuery.monthStart`, `MonthlyCloseService.close`
- Produces
  - `MonthlyStockRow`
    - 필드: `Long itemId, String sku, String itemName, String unit, Long warehouseId, String warehouseName, BigDecimal opening, receipt, returnIn, transferIn, issue, returnOut, disposal, transferOut, adjustment, closing, inTransit`
    - 나가는 열(issue·returnOut·disposal·transferOut)은 양수다.
  - `MonthlyStockReportService.report(Long storeId, YearMonth month, Long warehouseId /*nullable*/): List<MonthlyStockRow>`
  - `MonthlyStockReportService.parseMonth(String month): YearMonth`
    - `yyyy-MM`이 아니거나 이번 달(KST)보다 뒤면 `BusinessException(INVALID_INPUT)`

- [ ] **Step 1: 실패하는 테스트 작성**
  - 준비: 창고 "본점"·"1호점", 품목 BEAN. 원장은 직접 INSERT한다. API는 `getJson(mvc, token, "/api/reports/monthly-stock?month=...", status)`로 호출한다.
  - `유형별_열과_기초_기말`
    - 2026-09-10 ADJUSTMENT/OPENING +10 (본점)
    - 2026-10: RECEIPT +5, ISSUE −2, RETURN_IN +1, RETURN_OUT −1, DISPOSAL −0.5, TRANSFER_OUT −3, ADJUSTMENT/TRANSIT_LOSS −0.5
    - month=2026-10 본점 행: 기초 10, 입고 5, 고객반품 1, 이동입고 0, 출고 2, 공급처반품 1, 폐기 0.5, 이동출고 3, 조정 −0.5, 기말 9
  - `지난달_기록을_이번달에_정정하면_유형열이_순합계`
    - 2026-09 ISSUE −4
    - 2026-10 ISSUE +4 (reason CORRECTION, reversal_of = 그 id)
    - 10월 출고 = −4 (나가는 열 양수 규칙상 `−(+4)`), 기말 = 원장 전체 합
    - 열 값은 `−(유형 순합계)`로 고정한다.
  - `월경계_정각_기록은_새달`: 2026-11-01T00:00+09:00 RECEIPT +1 → 10월 입고 0, 11월 입고 1
  - `월을_넘긴_이동은_기말_이동중으로`
    - transfer 행을 직접 INSERT(또는 API로 요청·출발 후 `shipped_at`/`received_at`을 UPDATE)한다. transfer는 원장이 아니라 UPDATE 가능하다.
    - 10월: shipped_at=2026-10-30, received_at=2026-11-02, qty 3, 원장 TRANSFER_OUT −3 (10-30), TRANSFER_IN +3 (11-02)
    - 10월: 1호점 행 기말 0, 기말 이동중 3, 본점 이동출고 3
    - 11월: 1호점 이동입고 3, 기말 이동중 0
  - `스냅샷_유무와_무관하게_같은_결과`
    - 위 데이터를 넣고 10월 report를 A로 받는다.
    - `close(store, 2026-09)` 후 다시 받은 B가 A와 같다.
    - 2026-10에 처음 생긴 품목 MILK(9월 원장 없음)가 B에서 기초 0이다.
  - `이번달_조회_가능_미래달_400_형식오류_400`
    - 이번 달 200
    - 다음 달 400 `INVALID_INPUT`
    - `2026-13`·`202610`·빈 값·파라미터 없음 400
  - `모두_0인_행은_빠진다`: +5·−5가 9월에 끝난 품목은 10월에 없다.
  - `창고_필터와_다른_매장_창고_404`
  - `STAFF는_403_MANAGER는_200`
  - `다른_매장_원장은_보이지_않는다`
  - `정렬은_창고명_sku`

- [ ] **Step 2: 실패 확인**: `./gradlew test --tests '*MonthlyStockReportTest'` → 404/컴파일 실패

- [ ] **Step 3: `MonthlyStockQuery`에 SQL 추가** (모두 `store_id = ?`, warehouseId가 null이 아니면 `warehouse_id = ?`)
  - `hasSnapshot(storeId, YearMonth m): boolean`
  - `openingFromSnapshot(storeId, YearMonth prev, Long wh): Map<Key, BigDecimal>`
  - `openingFromLedger(storeId, Instant start, Long wh): Map<Key, BigDecimal>`
  - `monthSums(storeId, Instant start, Instant end, Long wh): Map<Key, Map<LedgerType, BigDecimal>>`
    - `GROUP BY item_id, warehouse_id, type`
  - `inTransitAt(storeId, Instant boundary, Long wh): Map<Key, BigDecimal>`
    - `transfer_line`과 `transfer`를 조인한다.
    - 조건: `t.shipped_at < ? AND (t.received_at IS NULL OR t.received_at >= ?)`
    - 키는 `(item_id, t.to_warehouse_id)`다.
  - `Key`는 `record Key(Long itemId, Long warehouseId)`다.
  - 이름(sku·name·unit·창고명)은 키 목록으로 item·warehouse를 한 번씩 조회해 채운다.

- [ ] **Step 4: 서비스와 컨트롤러 구현**
  - 서비스(`@Transactional(readOnly = true)`)
    1. warehouseId가 있으면 `warehouseService.get`을 호출한다.
    2. 기초는 `hasSnapshot(prev)`가 참이면 스냅샷, 아니면 원장에서 읽는다.
    3. 키를 합친다.
    4. 행을 계산하고, 모두 0인 행을 뺀 뒤 (창고명, sku) 순으로 정렬한다.
  - 기말 이동중 경계 = `monthStart(month.plusMonths(1))`다. 이번 달이면 미래 시각이어서 결과가 곧 현재 이동중과 같다.
  - 계획 Ruling: 스펙의 "이번 달은 잔액 in_transit"을 같은 결과인 단일 식으로 대체한다.
  - 컨트롤러: `@RestController @RequestMapping("/api/reports")`, `@PreAuthorize("hasAnyRole('OWNER','MANAGER')")`
    - `GET /monthly-stock` → `List<MonthlyStockRow>`
    - `month`는 `@RequestParam String`이고 `parseMonth`로 해석한다.

- [ ] **Step 5: 통과 확인, 전체 `./gradlew test`** → BUILD SUCCESSFUL

- [ ] **Step 6: 커밋** `feat: 월별 수불부 조회 API`
  - CLAUDE.md에 "API 요약 (4-1단계 수불부)" 표와 열 정의 한 줄을 추가한다.

### Task 3: CSV 내려받기

**Files:**
- Create: `MonthlyStockCsv.java`
- Modify: `ReportController.java`
- Test: `MonthlyStockCsvTest.java` (단위 테스트), `MonthlyStockReportTest`에 API 테스트 1개 추가

**Interfaces:**
- Consumes: Task 2 `MonthlyStockRow`, `report`, `parseMonth`
- Produces: `MonthlyStockCsv.toCsv(List<MonthlyStockRow>): byte[]` (static, BOM `EF BB BF` 포함 UTF-8)

- [ ] **Step 1: 실패하는 테스트 작성**
  - `머리글과_수량_형식`
    - 첫 줄: `창고,SKU,품목,단위,기초,입고,고객반품,이동입고,출고,공급처반품,폐기,이동출고,조정,기말,기말 이동중`
    - 수량은 `stripTrailingZeros().toPlainString()`이다. 10.000 → `10`, 0.500 → `0.5`, 0 → `0`
    - 줄 끝은 `\r\n`이다.
  - `BOM으로_시작`: 앞 3바이트가 `EF BB BF`다.
  - `특수문자_품목명은_따옴표_처리`: `원두, "특"\n` → `"원두, ""특""` + 줄바꿈 + `"`
  - `수식으로_시작하는_칸은_작은따옴표`
    - `=SUM(A1)` → `'=SUM(A1)`
    - `-커피` → `'-커피`
    - 수량 칸의 음수(`-0.5`)는 그대로 둔다. 텍스트 칸에만 적용한다.
  - (API) `CSV_내려받기_헤더`
    - `GET /api/reports/monthly-stock.csv?month=2026-10` → 200
    - Content-Type은 `text/csv;charset=UTF-8`이다.
    - Content-Disposition에 `filename*=UTF-8''%EC%88%98%EB%B6%88%EB%B6%80_2026-10.csv`가 포함된다(`ContentDisposition.attachment().filename(name, UTF_8)`).
    - 본문의 둘째 줄이 JSON 첫 행과 일치한다.

- [ ] **Step 2: 실패 확인** → 컴파일 실패

- [ ] **Step 3: 구현**
  - 텍스트 칸 = 창고·SKU·품목·단위다.
  - 수식 방지 → 따옴표 처리 순으로 적용한다.
  - 엔드포인트는 `ResponseEntity<byte[]>`를 돌려준다.

- [ ] **Step 4: 통과 확인, 전체 테스트**

- [ ] **Step 5: 커밋** `feat: 수불부 CSV 내려받기` (CLAUDE.md API 표에 행 추가)

### Task 4: 배치 — 월 마감과 정합성 검증

**Files:**
- Create: `dto/LedgerMismatch.java`, `LedgerReconcileService.java`
- Modify: `MonthlyStockQuery.java`(정합성 SQL), `global/batch/BatchConfig.java`, `global/batch/BatchScheduler.java`
- Test: `LedgerReconcileServiceTest.java`, `global/batch/MonthlyCloseJobTest.java`, `global/batch/LedgerReconcileJobTest.java`

**Interfaces:**
- Consumes: Task 1 `MonthlyCloseService.close`
- Produces
  - `LedgerMismatch(Long itemId, Long warehouseId, BigDecimal ledgerSum, BigDecimal onHand)`
  - `LedgerReconcileService.mismatches(Long storeId): List<LedgerMismatch>`
  - 잡 Bean 이름 `monthlyCloseJob`, `ledgerReconcileJob`

- [ ] **Step 1: 실패하는 테스트 작성**
  - `LedgerReconcileServiceTest`
    - `정상_업무_후_불일치_없음`: API로 초기재고·출고·이동 출발·도착을 한 뒤 `mismatches`가 빈 목록이다.
    - `잔액을_직접_바꾸면_잡힌다`
      - `UPDATE stock_balance SET on_hand = on_hand + 1 WHERE ...`. 잔액 테이블에는 트리거가 없다.
      - 결과 1건이고 ledgerSum과 onHand가 1 차이 난다.
      - 계획 Ruling: 스펙의 "트리거를 잠시 끄고"는 필요 없다. 트리거는 원장에만 있다.
  - `MonthlyCloseJobTest`
    - `runDate의_전월을_마감`
      - 자기 매장 원장을 `occurred_at = 1990-01-01`로 +3 INSERT한다.
      - `runDate = uniqueDate()`로 실행 → COMPLETED
      - 자기 매장 `month = runDate의 전월 1일` 행이 closing 3이다.
    - `같은_runDate_재실행은_JobInstanceAlreadyCompleteException`
  - `LedgerReconcileJobTest`
    - `불일치가_있어도_COMPLETED_writeCount에_건수`
      - 자기 매장 잔액을 망가뜨린 뒤 실행한다.
      - `stepExecution.getWriteCount() >= 1`이다. 다른 테스트 데이터가 있을 수 있어 하한만 본다.

- [ ] **Step 2: 실패 확인**

- [ ] **Step 3: 구현**
  - 정합성 SQL(매장 단위)
    - `stock_balance`(그 매장)와 원장 `GROUP BY item_id, warehouse_id` 합계를 `FULL OUTER JOIN`한다.
    - 조건: `COALESCE(on_hand,0) <> COALESCE(sum,0)`
  - 잡은 `storeIdReader`와 chunk 1, skip을 재사용한다.
    - `monthlyCloseJob` writer: `close(storeId, YearMonth.from(runDate).minusMonths(1))`
      - runDate는 `@Value("#{jobParameters['runDate']}") LocalDate`, `@StepScope` writer로 받는다.
    - `ledgerReconcileJob` writer
      - 불일치마다 `log.error("원장·잔액 불일치 storeId={} itemId={} warehouseId={} ledger={} onHand={}")`
      - 건수만큼 `StepSynchronizationManager.getContext().getStepExecution()`의 writeCount를 늘린다. 같은 효과의 다른 방식도 괜찮다.
  - 스케줄
    - `@Scheduled(cron = "0 0 2 1 * *", zone = "Asia/Seoul")` monthlyClose
    - `@Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")` ledgerReconcile

- [ ] **Step 4: 통과 확인, 전체 테스트**

- [ ] **Step 5: 커밋** `feat: 월 마감·정합성 검증 배치` (CLAUDE.md "배치 운영" 절 갱신)

### Task 5: 성능 비교와 마무리

**Files:**
- Create: `MonthlyReportBenchmarkTest.java`, `docs/benchmarks/2026-12-monthly-report.md`
- 조건부 Create: `V6__ledger_store_time_index.sql`
- Modify: CLAUDE.md

**Interfaces:**
- Consumes: Task 2 `report`, Task 1 `close`

- [ ] **Step 1: 벤치마크 테스트 작성**
  - `@EnabledIfEnvironmentVariable(named = "BENCH", matches = "1")`, `@IntegrationTest`
  - 준비
    - 새 매장, 품목 200 × 창고 3을 만든다.
    - 원장 500,000건을 `generate_series`로 INSERT한다.
      - `occurred_at`은 2025-12-01 ~ 2026-11-30에 고르게 분포한다.
      - type은 RECEIPT(+)/ISSUE(−)를 섞되, 품목·창고별 누적이 음수가 될 수 있다. 수불부는 원장만 읽으므로 상관없다. 잔액은 건드리지 않는다.
    - 비교용으로 다른 매장 하나에 원장 500,000건을 더 넣어 테이블 크기를 키운다.
    - `ANALYZE stock_ledger`
  - 측정: 2026-11 report를 시나리오마다 워밍업 3회 후 10회 실행한다. 중앙값 ms를 `[BENCH]`로 출력한다.
    - (a) 스냅샷 없음: 원장 대체 계산
    - (b) `close(store, 2026-10)` 후: 스냅샷
    - (c) (a)·(b)를 `CREATE INDEX idx_ledger_store_time ON stock_ledger (store_id, occurred_at)` 후 다시 측정하고 끝에 DROP
  - 시나리오별로 기초 SQL과 월 집계 SQL의 `EXPLAIN (ANALYZE, BUFFERS)` 첫 줄들을 출력한다.
  - 검증: (a)와 (b)의 결과 리스트가 같다.

- [ ] **Step 2: 실행**
  - Run: `BENCH=1 ./gradlew test --tests '*MonthlyReportBenchmarkTest'`
  - Expected: PASS, `[BENCH]` 줄 4개 이상

- [ ] **Step 3: 결과 문서 작성**
  - `docs/benchmarks/2026-12-monthly-report.md`에 다음을 쓴다: 환경, 데이터, 표(시나리오 × 중앙값), 실행 계획 요약, 결론
  - 인덱스가 (b) 기준 의미 있는 개선(대략 2배 이상)을 보이면 V6로 추가하고 이유를 적는다. 아니면 추가하지 않은 이유를 적는다. 어느 쪽이든 Ruling으로 남긴다.

- [ ] **Step 4: 최종 확인**
  - `./gradlew clean test` → BUILD SUCCESSFUL
  - 로컬 시연(bootRun)
    - 이번 달 수불부 JSON 조회
    - CSV를 받아 BOM과 머리글 확인

- [ ] **Step 5: 커밋** `perf: 월별 수불부 성능 비교`
  - CLAUDE.md 진행 상황을 완료로 갱신한다.
  - 결정 기록에 인덱스 결정을 남긴다(추가했을 때).
