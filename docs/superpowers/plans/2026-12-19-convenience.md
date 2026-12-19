# 7단계 편의 기능 구현 계획 (여러 품목 한 번에 처리 · 최근 품목 · 앱 설치)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 출고·폐기·고객 반품을 여러 품목 한 번에(전부 아니면 전무) 처리하는 API·화면, 내 최근 처리 품목 버튼, 휴대폰 홈 화면 설치를 추가한다.

**Architecture:** 일괄 API는 기존 `StockMovementService.run`(executor + idempotency) 안에서 `StockChange` 목록을 `StockService.applyAll`(정렬 잠금)에 넘긴다. 가용 부족은 `StockService`가 품목 id를 담은 예외로 바꿔 올리고, 일괄 서비스가 품목 이름 메시지로 바꾼다. 최근 품목은 처리자 인덱스를 타는 네이티브 SQL. 화면은 `MovementPage`를 "담기" 목록으로 바꾸고 일괄 API만 쓴다.

**Tech Stack:** Spring Boot 3.5 / Java 21 / JdbcTemplate·Querydsl / Testcontainers PG · React 19 + TS + Tailwind 4 (의존성 추가 금지)

**Spec:** `docs/superpowers/specs/2026-12-19-convenience-design.md`

## Global Constraints

- 응답·문서·커밋 메시지는 한국어. 커밋 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 재고 수량을 바꾸는 코드는 `StockService.apply/applyAll` 경로만. 새 SQL로 `stock_balance`를 바꾸지 않는다
- 재고를 바꾸는 POST는 `Idempotency-Key` 필수, 201
- 에러는 `BusinessException(ErrorCode[, message])`, 응답 `{code, message}`
- storeId는 `LoginMember`에서만, 다른 매장 리소스 404
- 테스트는 `@IntegrationTest`(Testcontainers PG), 헬퍼는 `TestFixtures`(`signup`, `createItem`, `createWarehouse`, `openStock`, `postWithKey`, `newKey`)
- 프론트 의존성 추가 금지. 재고 POST는 `useKeyedPost`로만. 상태 색은 글자와 함께
- 스키마 변경 없음(새 Flyway 없음)
- 백엔드 테스트: `cd backend && ./gradlew test` · 프론트: `cd frontend && npm run build && npm run check`

## Review Focus

1. 일괄 요청 중간 줄이 가용 부족 → 앞 줄의 원장·잔액도 남지 않아야 함(전부 롤백) — Task 1 테스트 `한_줄이라도_부족하면_전부_롤백`
2. 같은 키로 재시도(네트워크 끊김) → 두 번 처리되지 않고 같은 응답 — Task 1 `같은_키_재시도는_한_번만_처리`
3. 두 직원이 같은 품목들을 반대 순서로 담아 동시에 처리 → 교착 없이 둘 다 끝나거나 한쪽 409 — Task 1 `반대_순서_동시_처리도_교착_없음`
4. 담은 뒤 창고를 바꿈 → 다른 창고 기준 가용으로 처리되면 안 됨(화면이 목록을 비움) — Task 3 브라우저 확인
5. 처리 성공 후 같은 품목을 다시 담아 보냄 → 새 키(이전 키 재사용으로 422가 나면 안 됨) — Task 3 `useKeyedPost`가 성공 시 키를 버리는지 브라우저 확인(연속 출고 2회)

---

### Task 1: 일괄 처리 API

**Files:**
- Create: `backend/src/main/java/com/stockledger/domain/stock/InsufficientStockException.java`
- Create: `backend/src/main/java/com/stockledger/domain/stock/dto/BatchLine.java`, `IssueBatchRequest.java`, `DisposalBatchRequest.java`, `ReturnBatchRequest.java`, `BatchMovementResponse.java`
- Modify: `backend/src/main/java/com/stockledger/domain/stock/StockService.java` (`applyOne`)
- Modify: `backend/src/main/java/com/stockledger/domain/stock/StockMovementService.java`
- Modify: `backend/src/main/java/com/stockledger/domain/stock/StockMovementController.java`
- Modify: `backend/src/main/java/com/stockledger/domain/item/ItemRepository.java`
- Test: `backend/src/test/java/com/stockledger/domain/stock/StockBatchIntegrationTest.java`

**Interfaces:**
- Produces (HTTP):
  - `POST /api/issues/batch` `{warehouseId, purpose: SALE|USAGE, memo?, lines:[{itemId, qty}]}`
  - `POST /api/disposals/batch` `{warehouseId, reason: EXPIRED|DAMAGED|OTHER, memo?(OTHER면 필수), lines}`
  - `POST /api/returns/batch` `{warehouseId, memo(필수), lines}`
  - 201 `{lines: [MovementResponse]}` 요청 줄 순서. 모두 권한 전체
- Produces (Java): `InsufficientStockException extends BusinessException` with `Long getItemId()`, code `INSUFFICIENT_STOCK`, 기본 메시지

- [ ] **Step 1: 실패하는 테스트 작성** — `StockBatchIntegrationTest` (`StockMovementIntegrationTest`의 setUp·`postWithKey` 방식 그대로, 품목 3개 A·B·C, 창고 1개, 초기재고 A=10 B=5 C=0)
  - `여러_품목_출고_원장과_응답_순서`: `/api/issues/batch` lines [B 2, A 3], purpose SALE → 201, `lines[0].itemId == B`, `lines[0].available == 3`, `lines[1].available == 7`, ISSUE 원장 2행, reason SALE
  - `한_줄이라도_부족하면_전부_롤백`: lines [A 3, C 1] → 409, code `INSUFFICIENT_STOCK`, message에 C의 이름 포함, A 잔액 10 그대로, 원장 ISSUE 0행
  - `같은_키_재시도는_한_번만_처리`: 같은 키·같은 본문 2번 → 둘 다 201, 같은 `lines[0].ledgerId`, A 잔액 7
  - `폐기_기타는_메모_필수` → 400; `반품_메모_없으면_400`; `고객_반품_일괄`은 RETURN_IN 원장·잔액 증가
  - `같은_품목_중복이면_400` (code `INVALID_INPUT`), `줄_101개면_400`, `줄_0개면_400`
  - `다른_매장_품목이면_404` (code `ITEM_NOT_FOUND`), `비활성_품목이면_409` (`INACTIVE_TARGET`)
  - `STAFF도_일괄_출고_가능` → 201
  - `반대_순서_동시_처리도_교착_없음`: A·B 각 1000 개 초기재고, 스레드 2개가 `CountDownLatch`로 동시에 [A 1, B 1] / [B 1, A 1]을 20회씩 → 모두 201, A·B 잔액 각 960 (`StockMovementIntegrationTest`의 동시성 테스트 방식 참고)
  - 단건 회귀: 기존 `/api/issues` 가용 부족 응답 message가 `"가용 재고가 부족합니다."` 그대로

- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*StockBatchIntegrationTest"` → 404/405로 FAIL

- [ ] **Step 3: 구현**
  - DTO: `BatchLine(@NotNull Long itemId, @NotNull @DecimalMin(value="0", inclusive=false) @Digits(integer=9, fraction=3) BigDecimal qty)`. 요청 3종은 `@NotNull Long warehouseId`, `@NotNull @Size(min=1, max=100) List<@Valid @NotNull BatchLine> lines`, memo `@Size(max=200)`(반품은 `@NotBlank`), 폐기는 `DisposalRequest`와 같은 `@AssertTrue` 메모 검사. 응답 `BatchMovementResponse(List<MovementResponse> lines)`
  - 중복 품목: 서비스에서 검사 → `BusinessException(INVALID_INPUT, "같은 품목이 두 번 있습니다.")`
  - `ItemRepository.findAllByStoreIdAndIdIn(Long storeId, Collection<Long> ids): List<Item>` — 결과 수 < 요청 품목 수면 404 `ITEM_NOT_FOUND`, 하나라도 비활성이면 409 `INACTIVE_TARGET`. 창고는 `warehouseService.get` 후 비활성 409
  - `StockService.applyOne`: `strategy.apply`에서 code가 `INSUFFICIENT_STOCK`인 `BusinessException`을 잡아 `new InsufficientStockException(c.itemId())`로 다시 던진다(단건 메시지는 그대로)
  - `StockMovementService`: `run`을 `<T> T run(LoginMember me, String key, String path, Object request, Class<T> type, Supplier<T> work)`로 일반화(기존 호출은 `MovementResponse.class`). 공용 `BatchMovementResponse applyBatch(LoginMember me, Long warehouseId, List<BatchLine> lines, LedgerType type, LedgerReason reason, int sign, String memo)` — 검증 → `StockChange` 목록(qty × sign) → `stockService.applyAll` → `MovementResponse.from`. `InsufficientStockException`을 잡아 `BusinessException(INSUFFICIENT_STOCK, 이름 + ": 가용 재고가 부족합니다.")`. 공개 메서드 `issueBatch / disposeBatch / returnBatch(LoginMember, String key, XxxBatchRequest)`, path는 각 URL
  - 컨트롤러: 기존 단건과 같은 모양으로 3개 추가(`@ResponseStatus(CREATED)`, 권한 제한 없음)

- [ ] **Step 4: 통과 확인** — `./gradlew test` 전체 → 모두 PASS(기존 353개 + 새 테스트)

- [ ] **Step 5: 커밋** — `feat: 출고·폐기·고객 반품 일괄 처리 API`

### Task 2: 최근 처리 품목 API

**Files:**
- Modify: `backend/src/main/java/com/stockledger/domain/stock/StockQueryService.java`, `StockQueryController.java`
- Test: `backend/src/test/java/com/stockledger/domain/stock/RecentItemsIntegrationTest.java`

**Interfaces:**
- Produces: `GET /api/stocks/recent-items?warehouseId={id}` (warehouseId 필수, 권한 전체) → `List<StockRow>` 최대 8개, 최근 처리순. 다른 매장 창고 404
- Java: `StockQueryService.recentItems(Long storeId, Long memberId, Long warehouseId): List<StockRow>`

- [ ] **Step 1: 실패하는 테스트** — `RecentItemsIntegrationTest`
  - `내가_처리한_품목_최근순`: 품목 A·B·C 초기재고 후 내가 B 출고, A 출고 → 결과 첫 두 개 [A, B], `available` 값 맞음
  - `남의_기록은_제외`: STAFF가 처리한 품목은 OWNER 결과에 없음
  - `다른_창고_기록은_제외`
  - `최대_8개`: 품목 10개 출고 → 8개
  - `비활성_품목_제외`
  - `30일_지난_기록은_제외`: 원장은 UPDATE가 막혀 있으므로 `StockQueryService.recentItems`에 `Instant now` 받는 package-private 오버로드를 두고 now를 31일 뒤로 넘겨 빈 목록 확인(권장 수량 테스트와 같은 방식)
  - `다른_매장_창고면_404`

- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "*RecentItemsIntegrationTest"` → FAIL

- [ ] **Step 3: 구현** — `warehouseService.get(storeId, warehouseId)`로 소속 검증 후 JdbcTemplate:

```sql
SELECT i.id, i.sku, i.name, i.unit, w.id, w.name, b.on_hand, b.allocated, b.on_hand - b.allocated,
       b.in_transit, p.safety_stock
FROM (SELECT item_id, max(occurred_at) AS last_at
      FROM stock_ledger
      WHERE store_id = ? AND created_by = ? AND warehouse_id = ? AND occurred_at >= ?
      GROUP BY item_id) r
JOIN item i ON i.id = r.item_id AND i.active
JOIN warehouse w ON w.id = ?
JOIN stock_balance b ON b.item_id = r.item_id AND b.warehouse_id = w.id
LEFT JOIN stock_policy p ON p.item_id = r.item_id AND p.warehouse_id = w.id
ORDER BY r.last_at DESC
LIMIT 8
```
(실제 테이블·컬럼 이름은 Flyway 파일로 확인. `occurred_at >= now − 30일`.) 컨트롤러 경로는 `/stocks/recent-items`(`/stocks/{itemId}/ledger`와 겹치지 않음)

- [ ] **Step 4: 통과 확인** — `./gradlew test` → PASS

- [ ] **Step 5: 커밋** — `feat: 내 최근 처리 품목 API`

### Task 3: 출고·폐기·반품 화면을 "담기" 방식으로

**Files:**
- Create: `frontend/src/lib/cart.ts`
- Modify: `frontend/src/pages/stock/MovementPage.tsx`, `frontend/src/lib/types.ts`, `frontend/checks/lib.check.ts`
- 유지: `StocksPage.tsx`의 `navigate(path, { state: { picked } })` (받는 쪽이 한 줄 담긴 상태로 시작)

**Interfaces:**
- Consumes: Task 1 일괄 API, Task 2 `GET /stocks/recent-items`
- Produces (`cart.ts`, 순수 함수):
  - `interface CartLine { itemId: number; name: string; sku: string; unit: string; available?: number; qty: string }`
  - `addLine(lines: CartLine[], p: Picked): CartLine[]` — 이미 있으면 그대로(같은 배열 순서), 없으면 끝에 `qty: ''`로 추가
  - `lineError(l: CartLine, fromStock: boolean): string | undefined` — 빈칸/형식 오류 "0보다 큰 숫자(소수 3자리까지)", 가용 초과 "가용 {n}{unit}보다 많습니다"
  - `toBatchLines(lines: CartLine[]): { itemId: number; qty: number }[]`
- types: `BatchMovementResponse { lines: MovementResponse[] }`

- [ ] **Step 1: 실패하는 check** — `lib.check.ts`에 추가: `addLine` 중복 시 길이 그대로, 새 품목은 끝에 추가; `lineError` 빈칸·`'0'`·가용 초과(available 5, qty '6')는 메시지, 반품(fromStock false)은 가용 무시; `toBatchLines`는 `'1,200'` → 1200

- [ ] **Step 2: 실패 확인** — `npm run check` → import 오류로 FAIL

- [ ] **Step 3: 구현**
  - `cart.ts` 작성(`parseQty`, `fmtQty` 재사용, `Picked`는 `MovementPage`에서 export된 것 사용)
  - `MovementPage`: 상태를 `lines: CartLine[]`로. 화면 순서 = 최근 품목 버튼(`useApi<StockRow[]>('/stocks/recent-items', {warehouseId})`, 반품도 같은 목록) → 품목 고르기(`StockPicker`/`ItemPicker`, 항상 보임) → 담은 줄 목록(이름·SKU·가용·`QtyInput`·✕, 새로 담거나 이미 담긴 품목을 다시 고르면 그 줄 수량 칸에 포커스) → 목적/사유/메모 → sticky 버튼 "{n}개 품목 {title}하기"
  - 보내기: `post<BatchMovementResponse>(cfg.url + '/batch', {warehouseId, lines: toBatchLines(lines), purpose|reason|memo})`. 성공 → 목록 비움, 메모 비움, Notice "✓ {n}개 품목 {title} 완료" + 품목별 "이름 남은 가용 x단위"(반품은 생략 없이 같은 형식), 최근 품목 다시 불러오기. 실패 → `errorMessage` 표시, 목록 유지
  - 창고를 바꾸면 목록을 비운다(기존 "다른 창고로 바꾸면 다시 고른다" 규칙). `location.state.picked`가 있으면 한 줄 담긴 상태로 시작
  - 비활성화 조건: 줄 0개, 어느 줄이든 `lineError`, 메모 필수인데 비어 있음, 처리 중

- [ ] **Step 4: 확인** — `npm run build && npm run check` PASS. 백엔드·프론트를 띄우고(`node checks/seed.mjs` 데이터) 브라우저에서: 직원으로 2품목 출고 → 성공 문구·가용 감소, 연속으로 한 번 더 출고(422 없어야 함), 가용보다 많이 담으면 버튼 비활성, 다른 직원이 그사이 출고해 부족해지면 409 문구에 품목 이름, 최근 품목 버튼으로 담기, 창고 바꾸면 목록 비워짐, 현재고 줄 "출고"로 들어오면 한 줄 담김, 휴대폰 폭(390px)에서 버튼이 탭바에 가리지 않음

- [ ] **Step 5: 커밋** — `feat: 출고·폐기·반품 화면 여러 품목 담기와 최근 품목`

### Task 4: 홈 화면 설치(PWA manifest)

**Files:**
- Create: `frontend/public/manifest.webmanifest`, `frontend/public/icon.svg`, `frontend/public/icon-192.png`, `icon-512.png`, `icon-maskable-512.png`, `apple-touch-icon.png`
- Create: `frontend/checks/make-icons.mjs` (아이콘 생성 스크립트, 한 번 실행 후 결과 PNG를 커밋)
- Modify: `frontend/index.html`

**Interfaces:** 없음(정적 파일)

- [ ] **Step 1: 아이콘 생성 스크립트** — `make-icons.mjs`는 Node 내장 `zlib`만으로 PNG를 쓴다(의존성 금지): 배경 `#0f172a`, 가운데 흰색 상자 모양(재고 상자) 단순 도형. 크기 192·512·180, maskable은 도형을 가운데 60% 안에. `icon.svg`는 같은 그림을 손으로 작성
- [ ] **Step 2: 실행** — `node checks/make-icons.mjs` → `public/`에 PNG 4개 생성, Read 도구로 열어 그림 확인
- [ ] **Step 3: manifest·index.html** — manifest: `name "재고노트"`, `short_name "재고노트"`, `start_url "/"`, `display "standalone"`, `background_color`·`theme_color "#0f172a"`, `lang "ko"`, icons(192, 512, maskable 512 `purpose "maskable"`). index.html에 `<link rel="manifest">`, `<link rel="icon" href="/icon.svg">`, `<link rel="apple-touch-icon">`, `<meta name="apple-mobile-web-app-title" content="재고노트">`
- [ ] **Step 4: 확인** — `npm run build` 후 `dist/`에 manifest·아이콘 포함. 브라우저 개발자 도구 Application → Manifest에 오류 없음(설치 가능 경고는 HTTPS·서비스 워커 관련만 허용)
- [ ] **Step 5: 커밋** — `feat: 휴대폰 홈 화면 설치(manifest·아이콘)`

### Task 5: 문서 갱신

**Files:** Modify: `CLAUDE.md`

- [ ] **Step 1** — "진행 상황"에 7단계 항목(설계·계획 링크, 테스트 수), API 요약 2단계 표에 일괄 3개·`/stocks/recent-items` 추가, "화면 규칙"에 "출고·폐기·반품은 담기 목록 + 일괄 API", 결정 기록에 2026-12-19 줄(일괄 API 전부 아니면 전무, 서버는 중복 품목 400·화면이 합침, 최근 품목 30일·8개·서버 조회, PWA는 manifest만)
- [ ] **Step 2: 커밋** — `docs: 7단계 편의 기능 반영`
