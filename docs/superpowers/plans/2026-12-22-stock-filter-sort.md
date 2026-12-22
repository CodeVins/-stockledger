# A5 현재고 분류 필터·정렬 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 현재고 목록을 분류 칩으로 거르고 5가지 기준으로 서버에서 정렬하며, 고른 보기를 기기에 기억한다.

**Architecture:** `GET /api/stocks`의 검색 조건에 `category`·`uncategorized`·`sort`를 더해 `StockBalanceRepositoryImpl.search`의 where·orderBy를 바꾼다. 칩 숫자는 같은 where(분류 조건만 뺀)를 분류별로 group by 하는 `GET /api/stocks/categories`. 화면은 `StocksPage`에 칩·정렬 선택·표 머리 클릭을 붙이고 `localStorage`에 보기를 기억한다.

**Tech Stack:** Spring Boot 3.5 / Querydsl / Testcontainers PG, React 19 + TS + Tailwind 4

**Spec:** [docs/superpowers/specs/2026-12-22-stock-filter-sort-design.md](../specs/2026-12-22-stock-filter-sort-design.md)

## Global Constraints

- 정렬·거르기는 서버에서만(화면 정렬 금지). 모든 정렬의 마지막 동점 정리: 창고 이름, item id, warehouse id.
- `sort` 값: `NAME`(기본) · `SHORTAGE` · `AVAILABLE` · `EXPIRY` · `SKU`. 모르는 값 400 `INVALID_INPUT`.
- `category`(trim 후 같으면 일치)와 `uncategorized=true`를 같이 보내면 400 `INVALID_INPUT`.
- SHORTAGE: 안전재고 not null 이고 > 0인 행 먼저, 가용 ÷ 안전재고 오름차순; 나머지는 뒤에서 이름순. EXPIRY: `nextExpiresOn`(on_hand > 0 로트의 최소 유통기한, 지난 것 포함) 오름차순, 없는 행 뒤에서 이름순.
- categories: 같은 조건(warehouseId·belowSafety·keyword)에서 trim한 분류별 행 수, 분류 이름순, null 맨 뒤, count 0 없음.
- 화면 기억 키 `stocks.view` = `{category, uncategorized, sort, below}`, try/catch, 창고는 기억 안 함. 상태는 색 + 글자. 의존성 추가 금지.

## Review Focus

1. 같은 정렬로 두 페이지를 받을 때 겹치거나 빠지는 행이 없음 — 이름·가용 동점이 많은 데이터(Task 1 test).
2. 예전 데이터에 분류가 `" 원두"`처럼 공백 포함이면 칩·필터가 "원두"와 묶임 — API로는 trim돼 들어가므로 테스트에서 JdbcTemplate로 직접 넣음(Task 1·2 test).
3. 안전재고 0인 정책 → SHORTAGE에서 0으로 나누지 않고 뒤로 감(Task 1 test).
4. 기억값 JSON이 깨졌거나 sort가 예전에 없던 값 → 기본값으로(Task 3 check).
5. 기억된 분류가 칩 목록에서 사라짐 → "전체"로 돌아가 0건 화면에 갇히지 않음(Task 3 브라우저 확인).

---

### Task 1: 현재고 검색에 분류 거르기·정렬

**Files:**
- Create: `backend/src/main/java/com/stockledger/domain/stock/dto/StockSort.java` (enum `NAME, SHORTAGE, AVAILABLE, EXPIRY, SKU`)
- Modify: `domain/stock/dto/StockSearchCondition.java` → `record StockSearchCondition(Long warehouseId, Boolean belowSafety, String keyword, String category, Boolean uncategorized, StockSort sort)`
- Modify: `domain/stock/StockBalanceRepositoryImpl.java` (`search`: where에 분류 조건, `orderBy`를 sort별로), `StockQueryService.stocks`(category+uncategorized 동시 → `BusinessException(ErrorCode.INVALID_INPUT)`), `StockQueryController` 주석 갱신
- Test: `backend/src/test/java/com/stockledger/domain/stock/StockFilterSortIntegrationTest.java`

**Interfaces:**
- Produces: `StockBalanceRepositoryImpl`의 private `BooleanExpression[] baseWhere(Long storeId, StockSearchCondition cond)`(분류 조건 제외 — Task 2가 재사용)와 `BooleanExpression categoryWhere(StockSearchCondition cond)`; 분류 비교식은 `item.category.trim()`(Querydsl `StringExpression.trim()`).
- `new StockSearchCondition(...)` 기존 호출부는 `grep -rn "new StockSearchCondition"`으로 찾아 새 인자 null로.

- [ ] **Step 1: 실패하는 테스트** — 한 매장에 창고 1개, 품목(분류는 POST `/api/items`의 `category`):
  - `분류로_거르기_공백_차이_묶음`: 원두A(category "원두"), 원두B(JdbcTemplate로 `UPDATE item SET category=' 원두 '`), 우유("유제품"), 컵(분류 없음) 모두 초기재고 → `?category=원두` 2건, `?uncategorized=true` 1건(컵), `?category=원두&uncategorized=true` 400 `INVALID_INPUT`.
  - `정렬_NAME_기본`: 이름 "다","가","나" → 파라미터 없이 [가, 나, 다].
  - `정렬_SHORTAGE_비율순_정책없음과_0은_뒤`: A 가용 5/안전 10(0.5), B 1/10(0.1), C 정책 없음, D 안전 0 → [B, A, 그다음 C·D 이름순].
  - `정렬_AVAILABLE`: 가용 3, 1, 2 → 1, 2, 3 순.
  - `정렬_EXPIRY_날짜없음_뒤`: 관리 품목 두 개(유통기한 +10일, −1일), 비관리 품목 → [−1일, +10일, 비관리]. (로트 초기재고는 `LotTestSupport`의 방식대로 `expiresOn` 포함 opening)
  - `정렬_SKU`: SKU "B-2","A-1" → [A-1, B-2].
  - `페이지_경계_겹침_빠짐_없음`: 같은 이름·같은 가용 품목 7개, `sort=AVAILABLE&size=3` 로 page 0·1·2 → id 집합 7개, 중복 없음.
  - `모르는_정렬값_400`: `?sort=PRICE` 400.
- [ ] **Step 2:** `cd backend && ./gradlew test --tests "*StockFilterSortIntegrationTest"` → FAIL
- [ ] **Step 3:** 구현. SHORTAGE 정렬식: `new CaseBuilder().when(stockPolicy.safetyStock.gt(0)).then(0).otherwise(1)` asc, 이어 `available.divide(stockPolicy.safetyStock)` asc nulls last(0인 행은 앞 case가 1이라 나눗셈 결과는 순서에 영향 없도록 `when(safetyStock.gt(0)).then(available/safety).otherwise(null)`). EXPIRY: 최소 유통기한 하위 쿼리를 `OrderSpecifier(Order.ASC, expr, NullHandling.NullsLast)`. 그 뒤 공통 `item.name.asc()`(SKU 정렬만 `item.sku`), `warehouse.name.asc()`, `item.id.asc()`, `warehouse.id.asc()`.
- [ ] **Step 4:** 같은 명령 PASS, `./gradlew test` 전체 PASS(`StockQueryIntegrationTest`의 기존 SKU 순서 가정이 깨지면 그 테스트에 `sort=SKU`를 붙이고 ledger에 Ruling)
- [ ] **Step 5:** 커밋 `feat: 현재고 분류 거르기와 정렬 5가지`

### Task 2: 분류 칩용 `GET /api/stocks/categories`

**Files:**
- Create: `domain/stock/dto/CategoryCount.java` (`record CategoryCount(String category, long count)`)
- Modify: `StockBalanceRepositoryCustom` + `Impl` (`List<CategoryCount> categoryCounts(Long storeId, StockSearchCondition cond)`), `StockQueryService`, `StockQueryController` (`@GetMapping("/stocks/categories")`, 전체 권한, 같은 `@ParameterObject StockSearchCondition` — category·uncategorized·sort는 무시)
- Test: `StockFilterSortIntegrationTest`에 추가

**Interfaces:**
- Consumes: Task 1의 `baseWhere`.
- Produces: `GET /api/stocks/categories?warehouseId=&belowSafety=&keyword=` → `[{category, count}]`.

- [ ] **Step 1: 실패하는 테스트**
  - `분류_칩_숫자_공백묶음_null_맨뒤`: Task 1 첫 테스트와 같은 데이터 → `[{원두,2},{유제품,1},{null,1}]`(가나다순: 원 U+C6D0 < 유 U+C720), 합 = `/api/stocks` total(4).
  - `분류_칩은_창고와_미달_조건을_따름`: 창고 두 개 중 하나로 `warehouseId` 주면 그 창고 행만 셈, `belowSafety=true`면 미달 행만.
  - `다른_매장_분류_안_섞임`: 매장 B의 "원두"가 A 결과에 없음.
- [ ] **Step 2:** `./gradlew test --tests "*StockFilterSortIntegrationTest"` → 새 테스트 FAIL
- [ ] **Step 3:** 구현: `select(item.category.trim(), stockBalance.count())` + `joined` + `baseWhere` + `groupBy(item.category.trim())` + `orderBy(item.category.trim().asc().nullsLast())`. (빈 문자열은 저장 규칙상 없음)
- [ ] **Step 4:** PASS, `./gradlew test` 전체 PASS
- [ ] **Step 5:** 커밋 `feat: 현재고 분류별 건수 API`

### Task 3: 현재고 화면 — 칩·정렬·기억·표 머리

**Files:**
- Modify: `frontend/src/lib/types.ts` (+ `StockSort`, `CategoryCount`)
- Modify: `frontend/src/lib/format.ts` (+ `stockSortLabel: Record<StockSort, string>`, `readStockView(raw: string | null): StockView`, `type StockView = { category: string | null; uncategorized: boolean; sort: StockSort; below: boolean }`)
- Modify: `frontend/src/pages/stock/StocksPage.tsx`
- Modify: `CLAUDE.md`
- Test: `frontend/checks/lib.check.ts`

**Interfaces:**
- Consumes: Task 1·2 API.

- [ ] **Step 1: 실패하는 검사**
  ```ts
  const DEF = { category: null, uncategorized: false, sort: 'NAME', below: false }
  assert.deepEqual(readStockView(null), DEF)
  assert.deepEqual(readStockView('{broken'), DEF)
  assert.deepEqual(readStockView('{"sort":"PRICE","below":true}'), { ...DEF, below: true })
  assert.deepEqual(readStockView('{"category":"원두","sort":"SHORTAGE"}'), { ...DEF, category: '원두', sort: 'SHORTAGE' })
  assert.equal(stockSortLabel.SHORTAGE, '부족한 순')
  ```
  라벨: NAME 이름순 · SHORTAGE 부족한 순 · AVAILABLE 가용 적은 순 · EXPIRY 유통기한 빠른 순 · SKU SKU순.
- [ ] **Step 2:** `cd frontend && npm run check` → FAIL
- [ ] **Step 3:** 구현.
  - `StocksPage`: 초기 상태 `readStockView(localStorage 읽기 try/catch)`, 바뀔 때마다 저장(try/catch). `usePaged('/stocks', { warehouseId, keyword, belowSafety, sort, category, uncategorized: uncategorized || undefined })`.
  - 칩: `useApi<CategoryCount[]>('/stocks/categories', { warehouseId, keyword, belowSafety })`. `[전체 N]`(N = 칩 합) + 분류 칩 + null이면 `분류 없음`. 고른 칩은 진한 배경 + `✓ `. 줄은 `flex gap-2 overflow-x-auto` 한 줄. 칩 목록이 도착했는데 기억된 category가 없으면 전체로.
  - 정렬 `Select` aria-label "정렬", 옵션은 `stockSortLabel`.
  - PC 표 머리: `Table head`가 문자열 배열이면 그대로 두고, 품목·SKU·가용·안전재고·상태 머리를 버튼(`<button>` 글자 + 정렬 중이면 ` ▲`)으로 넘긴다(`Table`이 ReactNode를 받는지 확인, 안 받으면 `head` 타입을 `ReactNode[]`로 넓힘).
  - 빈 목록: category/uncategorized가 있으면 "이 분류에 재고가 없습니다."
  - 검색칸 placeholder를 "품목 이름·SKU·바코드"로(6단계 미뤄 둔 점 해결).
- [ ] **Step 4:** `npm run check`·`npm run build` PASS
- [ ] **Step 5: 브라우저 확인** (seed + 분류 넣은 품목): 칩 거르기·숫자 합 = 건수, 정렬 5가지 바꾸고 더 보기, 새로고침 후 기억, 기억된 분류 품목의 분류를 바꾼 뒤 새로고침 → 전체로, PC 머리 클릭, 창 폭을 줄일 수 있으면 휴대폰 폭 칩 가로 스크롤(안 줄면 미확인으로 기록).
- [ ] **Step 6:** CLAUDE.md(API 요약 2단계 표에 `/api/stocks` 새 파라미터·`/api/stocks/categories`, 진행 상황, 결정 기록 "A5: 정렬·분류는 서버, 부족한 순은 비율", 미뤄 둔 점에서 "품목 목록 검색칸 문구" 중 현재고 부분 갱신) 갱신, 커밋 `feat: 현재고 분류 칩·정렬·보기 기억`
