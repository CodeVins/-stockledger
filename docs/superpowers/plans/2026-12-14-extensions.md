# 6단계 확장 기능 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 재고 실사, 품목 바코드(검색·카메라 스캔), CSV 품목 일괄 등록, 권장 발주 수량을 백엔드와 화면에 추가한다.

**Architecture:** 실사는 이동(`TransferService`)과 같은 문서 패턴(`@Version` 문서 + `StockCommandExecutor` → `IdempotencyService` → `StockService.applyAll`)을 따른다. 바코드는 `item` 컬럼 + 검색 조건, CSV는 서버 파서 + 미리보기/등록 두 API, 권장 수량은 읽기 전용 집계 쿼리다.

**Tech Stack:** Spring Boot 3.5 · Java 21 · Querydsl · Flyway · PostgreSQL 17 · Testcontainers / React 19 · TS · Tailwind 4 (의존성 추가 금지)

**Spec:** `docs/superpowers/specs/2026-12-14-extensions-design.md`

## Global Constraints

- 스키마 변경은 새 파일 `V7__extensions.sql` 하나로 한다. 기존 마이그레이션은 수정하지 않는다.
- 재고 수량은 `StockService.apply/applyAll`로만 바꾼다. 재고를 바꾸는 POST는 Idempotency-Key 필수, 화면에서는 `useKeyedPost`로 보낸다.
- 에러는 `BusinessException(ErrorCode)`로 던진다. 새 코드: `STOCK_COUNT_NOT_FOUND`(404), `COUNT_ALREADY_OPEN`(409), `INVALID_COUNT_STATUS`(409), `COUNT_CONFLICT`(409), `DUPLICATE_BARCODE`(409), `IMPORT_INVALID`(400).
- 테넌트 격리: `findByIdAndStoreId`, 다른 매장은 404.
- 테스트는 `@IntegrationTest`(Testcontainers)로 하고, H2는 쓰지 않는다.
- Java 파일은 CRLF라 여러 줄 편집은 Edit 도구로 한다.
- 화면 규칙: 상태는 `Badge`(색+글자), 확인 창은 `ConfirmSheet`, 수량은 `Qty`. 휴대폰 터치 영역은 48px 이상이다.
- 각 Task가 끝나면 CLAUDE.md의 API 요약·진행 상황을 갱신해 같은 커밋에 넣는다.

## Review Focus

- **실사 중에 같은 품목이 출고된 경우**: 확정은 차이만 더하므로 출고가 지워지지 않아야 한다 → Task 1 테스트 `확정은_차이만_더해_실사_중_출고를_지우지_않는다`.
- **실사 확정에서 차이를 빼다가 가용이 모자란 경우**(할당된 재고): 전체 롤백 + 409 → Task 1 `확정_중_가용_부족이면_전부_롤백`.
- **한국어 엑셀 CP949 CSV와 BOM 붙은 UTF-8 CSV**: 둘 다 같은 결과로 읽혀야 한다 → Task 5 파서 테스트.
- **미리보기 후 다른 사람이 같은 SKU를 먼저 등록한 경우**: 등록 시 서버가 다시 검증한다. 이때 해당 줄은 EXISTS로 건너뛰고 오류는 아니다 → Task 5 `등록은_다시_검증해_그사이_생긴_SKU를_건너뛴다`.
- **권장 수량에 정정 행이 섞인 경우**: 출고 후 정정하면 사용량 0 → 권장 null → Task 7 `정정된_출고는_사용량에서_상계된다`.

---

### Task 1: V7 마이그레이션 + 재고 실사 백엔드

**Files:**
- Create: `backend/src/main/resources/db/migration/V7__extensions.sql`
- Create: `backend/src/main/java/com/stockledger/domain/count/{StockCount,StockCountLine,StockCountStatus,StockCountRepository,StockCountService,StockCountController}.java`, `count/dto/{StockCountCreateRequest,CountLineRequest,StockCountSummary,StockCountDetail}.java`
- Modify: `LedgerReason.java`(+`COUNT`), `ErrorCode.java`, `GlobalExceptionHandler.handleOptimisticLock`(StockCount → `COUNT_CONFLICT`)
- Test: `backend/src/test/java/com/stockledger/domain/count/StockCountIntegrationTest.java`

**Interfaces:**
- Produces: `StockCountService.{create(me, req), putLine(me, id, itemId, qty), deleteLine(me, id, itemId), complete(me, key, id), cancel(me, id), detail(storeId, id), search(storeId, warehouseId, status, pageable)}`, all returning `StockCountDetail` except search (`PageResponse<StockCountSummary>`).
- `StockCountDetail(Long id, StockCountStatus status, Long warehouseId, String warehouseName, String memo, Instant createdAt, String createdByName, Instant completedAt, String completedByName, long version, List<Line> lines)`.
- `Line(Long itemId, String sku, String itemName, String unit, BigDecimal countedQty, BigDecimal bookQty, BigDecimal diff, String countedByName, Instant countedAt)`.
- `StockCountSummary(Long id, StockCountStatus status, Long warehouseId, String warehouseName, Instant createdAt, long lineCount, long diffCount)`.

V7 내용(스펙 1·2절):
- `stock_count`, `stock_count_line` 테이블과 부분 유니크 `uk_stock_count_open (warehouse_id) WHERE status='OPEN'`.
- reason CHECK DROP/ADD에 `'COUNT'` 추가.
- `item.barcode VARCHAR(50)` + `uk_item_store_barcode (store_id, barcode) WHERE barcode IS NOT NULL`.

- [ ] **Step 1: 실패하는 통합 테스트 작성** (`StockCountIntegrationTest`)
  - `실사_시작_입력_확정하면_차이만큼_ADJUSTMENT_COUNT_원장`
    - 준비: 초기재고 10.
    - 동작: 센 수량 8 입력 → 확정.
    - 기대: on_hand 8. 원장 행은 type ADJUSTMENT, reason COUNT, qty −2, refType `STOCK_COUNT`.
  - `확정은_차이만_더해_실사_중_출고를_지우지_않는다`
    - 준비: 초기 10.
    - 동작: 8 입력(book 10) → 출고 1 → 확정.
    - 기대: on_hand 7.
  - `확정_중_가용_부족이면_전부_롤백`
    - 준비: 초기 10, 이동 요청으로 할당 9.
    - 동작: 0 입력 → 확정.
    - 기대: 409 `INSUFFICIENT_STOCK`, status OPEN 그대로, on_hand 10.
  - `창고당_진행_중_실사는_하나`: 두 번째 POST는 409 `COUNT_ALREADY_OPEN`.
  - `같은_품목_다시_입력하면_덮어쓴다`
    - 동작: 5 입력 → 출고 1 → 6 입력.
    - 기대: 줄 1개, counted 6, book 9.
  - `세지_않은_품목은_그대로`
  - `직원은_확정_403_취소_403_입력은_가능`
  - `다른_매장_실사는_404`
  - `확정된_실사_원장은_정정_불가`: `/api/ledger/{id}/reverse` → 409 `REVERSE_NOT_ALLOWED`.
  - `완료_후_입력은_409_INVALID_COUNT_STATUS`
- [ ] **Step 2: 실행해 실패 확인.**
  - 명령: `cd backend && ./gradlew test --tests '*StockCountIntegrationTest'`
  - 기대: 컴파일 실패 또는 404.
- [ ] **Step 3: V7과 도메인 구현.**
  - 줄 입력: `book_qty`는 `stock_balance.on_hand`를 읽는다(행 없으면 0).
  - 확정 흐름은 `TransferService.ship`과 같다: `executor` → `idempotency.run` → `count.complete()` → `flush` → `applyAll`.
  - 확정할 때 diff≠0인 줄만 `StockChange(ADJUSTMENT, COUNT, BalanceDelta.onHand(diff), ref "STOCK_COUNT", count.id)`로 만든다.
  - 줄 입력·취소는 Idempotency-Key 없이 `@Transactional`로 처리한다.
- [ ] **Step 4: 전체 테스트 실행.**
  - 명령: `./gradlew test`
  - 기대: 모두 PASS(기존 320개 + 신규).
- [ ] **Step 5: CLAUDE.md(API 요약 "6단계 재고 실사", 진행 상황) 갱신 후 커밋** `feat: 재고 실사 API`

### Task 2: 재고 실사 화면

**Files:**
- Create: `frontend/src/pages/count/CountPages.tsx` (`CountListPage`, `CountDetailPage`)
- Modify: `frontend/src/App.tsx`(`/counts`, `/counts/:id`), `components/Layout.tsx` MENU(`/counts` '재고 실사', access 전체), `lib/types.ts`(`StockCountDetail`, `StockCountSummary`), `lib/format.ts`(`countStatus` [label, tone])

**Interfaces:** Task 1의 DTO 모양 그대로 `types.ts`에 옮긴다.

- [ ] **Step 1: 목록 화면**
  - 작업 창고의 OPEN 실사가 있으면 "이어서 세기" 큰 버튼을 보여 준다.
  - 없으면 "실사 시작"을 보여 준다(POST 후 상세로 이동).
  - 아래에 지난 실사 목록을 둔다.
- [ ] **Step 2: 상세 화면 (OPEN)**
  - 행: `/stocks?warehouseId=` 현재고 행 + 이미 센 줄.
  - 줄마다 장부, 센 수량 `QtyInput`, 차이 `Qty signed`("일치"는 ok Badge)를 보여 준다.
  - 센 수량은 blur/Enter 때 PUT으로 저장한다(저장 중·실패 표시).
  - 검색칸과 "안 센 품목만" 토글을 둔다.
  - 상단에 "세는 동안 해당 품목은 출고·입고하지 마세요" Notice(warn)를 둔다.
  - Manager에게만 "확정"(ConfirmSheet에 차이 줄 요약)과 "취소" 버튼이 보인다.
- [ ] **Step 3: 상세 화면 (COMPLETED/CANCELED)**: 읽기 전용 표(차이 있는 줄 위로).
- [ ] **Step 4: 검증**
  - `npm run build`, `npm run check` 통과.
  - 브라우저에서 직원으로 실사 시작·입력, 사장으로 확정 → 현재고와 처리 내역에 "조정 · 실사"가 나오는지 확인한다(`reasonLabel`에 `COUNT: '실사'` 추가).
- [ ] **Step 5: CLAUDE.md 진행 상황 갱신 후 커밋** `feat: 재고 실사 화면`

### Task 3: 바코드 백엔드

**Files:**
- Modify: `item/Item.java`(`barcode` 필드, 생성자 인자, `update`에서 `""`→null 지우기), `ItemCreateRequest`/`ItemUpdateRequest`(`@Size(max=50) String barcode`), `ItemResponse`(+barcode), `ItemService`(중복 시 `DUPLICATE_BARCODE`), `ItemRepositoryImpl.keywordContains`, `StockBalanceRepositoryImpl.keywordContains`(`or item.barcode.eq(k)`), `StockRow`(+barcode)
- Test: `ItemIntegrationTest`, `StockQueryIntegrationTest`에 테스트 추가

- [ ] **Step 1: 실패하는 테스트**
  - `바코드로_품목과_현재고를_찾는다`: keyword = 바코드 전체 → 1건. 부분 문자열로는 안 찾아진다.
  - `같은_매장_바코드_중복은_409`: 다른 매장은 같은 바코드 허용.
  - `수정에서_빈_문자열은_바코드를_지운다_null은_유지`
- [ ] **Step 2:** 실패 확인 → **Step 3:** 구현 → **Step 4:** `./gradlew test` 전체 PASS.
- [ ] **Step 5:** CLAUDE.md 1단계 API 줄에 barcode 메모 후 커밋 `feat: 품목 바코드`

### Task 4: 바코드 화면 (스캔·Enter 선택)

**Files:**
- Create: `frontend/src/components/Scanner.tsx`
  - `export const canScan: boolean` (`'BarcodeDetector' in window && !!navigator.mediaDevices?.getUserMedia`)
  - `export function ScanButton({ onCode }: { onCode: (code: string) => void })`: Sheet 안 `<video>`로 후면 카메라를 열고, `BarcodeDetector.detect`를 200ms마다 실행한다. 첫 값에서 닫고 스트림을 정지한다. `canScan`이 false면 null을 렌더한다.
- Modify: `Pickers.tsx`
  - StockPicker·ItemPicker 검색칸 옆에 ScanButton을 둔다.
  - Enter를 쳤을 때 결과가 정확히 1개면 `onPick`한다.
- Modify: `MasterPages.tsx` 품목 추가·수정 Sheet에 바코드 칸과 ScanButton을 둔다.
- Modify: `CountPages.tsx` 검색칸에 같은 동작을 넣는다.
- Modify: `types.ts` `Item.barcode`, `StockRow.barcode`

- [ ] **Step 1:** 구현(`BarcodeDetector`는 TS 기본 타입에 없으므로 `Scanner.tsx` 안에서 최소 선언).
- [ ] **Step 2:** `npm run build`.
- [ ] **Step 3: 브라우저 확인(PC localhost)**
  - 품목에 바코드를 저장한다.
  - 출고 품목 고르기에서 바코드를 입력하고 Enter를 치면 바로 선택되는지 확인한다.
  - 카메라 스캔은 데스크톱 크롬 지원 여부에 따라 버튼 표시만 확인한다(실기기 확인은 배포 후 → CLAUDE.md "다음에 이어서 볼 것"에 기록).
- [ ] **Step 4:** 커밋 `feat: 바코드 스캔과 Enter 선택`

### Task 5: CSV 일괄 등록 백엔드

**Files:**
- Create: `item/importer/ItemCsvParser.java`
  - `static List<Row> parse(byte[] bytes)`
  - `Row(int line, Map<String,String> cells)`
  - 머리글 별칭: `SKU|sku`, `이름|name`, `단위|unit`, `분류|category`, `바코드|barcode`, `초기재고|opening`
  - 1000줄 초과, 필수 머리글 없음, 빈 파일 → `BusinessException(INVALID_INPUT)`
- Create: `item/importer/ItemImportService.java`, `item/importer/dto/{ImportPreview,ImportRow}.java`
- Modify: `ItemController`(`POST /api/items/import/preview`, `POST /api/items/import`, multipart `file` + `warehouseId` 선택)
- Test: `ItemCsvParserTest`(단위), `ItemImportIntegrationTest`

**Interfaces:**
- `ImportRow(int line, String sku, String name, String unit, String category, String barcode, BigDecimal opening, ImportStatus status /* NEW, EXISTS, ERROR */, List<String> errors)`
- `ImportPreview(int newCount, int existsCount, int errorCount, List<ImportRow> rows)`
- 등록 응답은 `ImportPreview`(실제로 등록된 결과). 오류가 있으면 `BusinessException(IMPORT_INVALID)`. 본문은 `{code,message,preview}`인데, 기존 응답 모양을 깨지 않으려고 컨트롤러에서 400 + `ImportPreview`를 직접 반환한다(Claude 판단).

인코딩 판별:
```java
CharsetDecoder d = UTF_8.newDecoder().onMalformedInput(REPORT).onUnmappableCharacter(REPORT);
try { text = d.decode(ByteBuffer.wrap(bytes)).toString(); }
catch (CharacterCodingException e) { text = new String(bytes, Charset.forName("MS949")); }
if (text.startsWith("﻿")) text = text.substring(1);
```

- [ ] **Step 1: 실패하는 파서 단위 테스트**
  - `UTF8_BOM과_CP949가_같은_결과`
  - `따옴표_안의_쉼표와_줄바꿈과_두겹따옴표`
  - `머리글_순서가_달라도_이름으로_찾는다`
  - `빈_줄은_건너뛴다`
  - `1001줄이면_INVALID_INPUT`
- [ ] **Step 2: 실패하는 통합 테스트**
  - `미리보기는_저장하지_않고_NEW_EXISTS_ERROR를_표시`: 필수 빈칸, 파일 안 SKU 중복, 기존 바코드 중복, 음수 초기재고.
  - `오류가_있으면_등록은_400이고_아무것도_안_생긴다`
  - `등록은_NEW만_만들고_초기재고는_OPENING_원장`
  - `초기재고_열이_있는데_창고가_없으면_400`
  - `등록은_다시_검증해_그사이_생긴_SKU를_건너뛴다`
  - `같은_키_재요청은_한_번만_등록`
  - `직원은_403`
- [ ] **Step 3:** 구현.
  - 등록 흐름은 `executor` → `idempotency.run`(지문 `"POST /api/items/import " + sha256(bytes) + " " + warehouseId`).
  - NEW 줄을 `itemRepository.save`한 뒤, 초기재고 > 0인 줄을 `applyAll(ADJUSTMENT, OPENING)`으로 적용한다.
- [ ] **Step 4:** `./gradlew test` 전체 PASS.
- [ ] **Step 5:** CLAUDE.md API 요약 갱신 후 커밋 `feat: 품목 CSV 일괄 등록 API`

### Task 6: CSV 일괄 등록 화면

**Files:**
- Create: `frontend/src/pages/master/ImportPage.tsx` (`/items/import`, Manager)
- Modify: `App.tsx`, `MasterPages.tsx` 품목 화면에 "CSV로 등록" 버튼
- Modify: `lib/api.ts`
  - `postWithKey`가 FormData 본문을 받도록 한다.
  - 키는 `keyFor`에 파일 이름+크기+lastModified+warehouseId 문자열로 넘긴다.

- [ ] **Step 1: 화면**
  - "양식 내려받기": Blob + BOM으로 `SKU,이름,단위,분류,바코드,초기재고` 머리글과 예시 2줄.
  - 파일 선택 → 창고 선택(초기재고 열이 있을 때만 필수) → 미리보기 표.
    - ERROR 줄은 red 배경에 사유, EXISTS 줄은 muted Badge "이미 있음".
  - 오류가 0일 때만 "N개 등록"을 누를 수 있다. 등록 후에는 결과 요약과 품목 목록 링크를 보여 준다.
- [ ] **Step 2:** `npm run build`, `npm run check`.
- [ ] **Step 3: 브라우저 확인**: 오류 있는 파일 → 버튼 잠김, 고친 파일 → 등록 → 현재고에 초기재고 반영.
- [ ] **Step 4:** 커밋 `feat: CSV 일괄 등록 화면`

### Task 7: 권장 발주 수량 백엔드

**Files:**
- Create: `domain/purchase/suggest/{ReorderSuggestionService,ReorderSuggestion}.java`
- Modify: `PurchaseOrderController`(`GET /api/purchase-orders/suggestions`, OWNER·MANAGER), `StockLedgerRepositoryCustom/Impl`(`usageSince`, `firstEntryAt`)
- Test: `ReorderSuggestionIntegrationTest`

**Interfaces:**
- `ReorderSuggestion(Long itemId, BigDecimal dailyUsage, int days, int leadTimeDays, BigDecimal safetyStock, BigDecimal available, BigDecimal inTransit, BigDecimal onOrder, BigDecimal suggestedQty /* null = 기록 부족 */)`
- `List<ReorderSuggestion> suggest(Long storeId, Long warehouseId, Long supplierIdOrNull, List<Long> itemIds)`
  - itemIds 1~100, 아니면 `INVALID_INPUT`.
  - 다른 매장의 창고·공급처·품목은 404.

계산(스펙 4절, `now`는 `Clock` 주입):
- 사용량 = −Σqty, 대상은 type ∈ {ISSUE, DISPOSAL, TRANSFER_OUT}, `occurred_at ≥ now−days`.
- `days = clamp(오늘 − 첫 원장 날짜(KST), 7, 28)`.
- 사용량 ≤ 0이면 `suggestedQty = null`.
- 그 외 `ceil(max(0, daily×(lead+7) + safety − (available+inTransit+onOrder)))`.
- `onOrder` = 그 창고·품목의 ORDERED·PARTIALLY_RECEIVED 줄 `ordered − received`(반품은 무관).
- 일평균은 소수 셋째 자리 반올림이다.

- [ ] **Step 1: 실패하는 테스트**
  - `최근_사용량과_리드타임으로_권장_수량`
    - 준비: 리드타임 2, 안전 5, 14일 전 첫 기록, 출고 합 21(일평균 1.5), 가용 7.
    - 기대: ceil(1.5×9+5−7)=12.
  - `기록이_7일보다_짧으면_7일로_나눈다`
  - `정정된_출고는_사용량에서_상계된다`: 결과 null.
  - `DRAFT는_빼고_ORDERED_남은_수량은_뺀다`
  - `공급처_없으면_정책_공급처_리드타임_그것도_없으면_0`
  - `직원은_403`
  - 날짜 고정은 `occurred_at`을 직접 넣을 수 없으므로 테스트용 `Clock` 빈을 `@MockitoBean` 또는 서비스에 `now` 인자를 둔 패키지 메서드로 검증한다(Claude 판단: 서비스 메서드에 `Instant now` 인자 버전을 두고 컨트롤러는 `Instant.now()` 전달).
- [ ] **Step 2:** 실패 확인 → **Step 3:** 구현 → **Step 4:** `./gradlew test` 전체 PASS.
- [ ] **Step 5:** CLAUDE.md 갱신 후 커밋 `feat: 권장 발주 수량 API`

### Task 8: 권장 발주 수량 화면

**Files:**
- Modify: `pages/purchase/LinesEditor.tsx`
  - props에 `warehouseId`, `supplierId`를 추가한다.
  - 줄 itemIds가 바뀌면 `/purchase-orders/suggestions`를 조회한다.
  - 줄 아래에 근거 문장을 보여 준다: "권장 12 (하루 1.5 × 9일 + 안전 5 − 보유 7)", null이면 "사용 기록 부족".
  - 상단에 "권장 수량 채우기" 버튼을 둔다.
- Modify: `PurchaseOrderFormPage.tsx`(props 전달), `MasterPages.tsx` ItemDetail 정책 표에 "권장" 열(창고별 1회 조회)
- Modify: `lib/format.ts`
  - `suggestionText(s)` 순수 함수를 추가한다.
  - `checks/lib.check.ts`에 assert: 정상, null, onOrder 포함 문장.

- [ ] **Step 1:** 구현 → **Step 2:** `npm run build`, `npm run check`.
- [ ] **Step 3: 브라우저 확인**: 시연 데이터로 발주서 작성 → 권장 문장 → 채우기 → 저장.
- [ ] **Step 4: CLAUDE.md 마무리** — 진행 상황 6단계 [x], 테스트 수, 결정 기록 1줄 → 커밋 `feat: 권장 발주 수량 화면`
