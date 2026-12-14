# 6단계 확장 기능 설계 — 재고 실사 · 바코드 · CSV 일괄 등록 · 권장 발주 수량

작성 2026-12-14 · 브랜치 `feature/extensions` (`feature/frontend`에서 분기, Claude 판단)

## 왜

5단계 화면까지 써 보면서 실제 매장에서 막히는 지점 네 가지를 채운다.

- **장부와 실물이 어긋난다.** 지금은 정정·폐기로만 맞출 수 있다.
- **처음 품목 수십 개를 하나씩 입력해야 한다.**
- **휴대폰으로 품목을 찾을 때 이름을 쳐야 한다.**
- **발주 수량은 사장이 감으로 정한다.**

## 사용자가 정한 것

| 질문 | 결정 |
| --- | --- |
| 실사 차이 기준 | 셀 때의 장부와 비교. 실사 중에도 출고·입고는 막지 않는다 |
| CSV에 이미 있는 SKU·틀린 줄 | 미리보기 후 전부 or 없음. 오류가 하나라도 있으면 등록하지 않는다. 이미 있는 SKU는 건너뛴다 |
| 권장 발주 수량 | 제안만 표시. 자동 발주는 지금처럼 정해 둔 발주 수량을 쓴다 |
| 순서 | 실사 → 바코드 → CSV → 권장 수량 (CSV가 바코드 열을 받으므로 바코드가 먼저) |

## 목표 아닌 것

- 실사 중 창고 잠금.
- 실사 결과의 재승인 흐름(사장이 한 번 확정하면 끝).
- CSV로 기존 품목 수정.
- 권장 수량으로 자동 발주.
- 바코드 라이브러리 추가(프론트 의존성 추가 금지 규칙).
- 아이폰 카메라 스캔.

---

## 1. 재고 실사

### 흐름

1. 직원이 작업 창고에서 **실사 시작**을 누른다. 창고마다 진행 중인 실사는 1개뿐이다.
2. 품목마다 **센 수량**을 입력한다.
   - 서버는 입력하는 순간의 실재고(`on_hand`)를 `book_qty`로 함께 저장한다.
   - 같은 품목을 다시 입력하면 센 수량과 `book_qty`를 둘 다 새로 저장한다.
3. 사장·매니저가 **실사 확정**을 누른다.
   - 줄마다 `차이 = 센 수량 − book_qty`가 0이 아니면 그만큼 실재고를 더하거나 뺀다.
   - 원장은 `ADJUSTMENT / COUNT`로 남긴다.
4. 세지 않은 품목은 그대로 둔다(부분 실사 허용).

**확정 방식** (Claude 판단): 실재고를 센 수량으로 "덮어쓰지" 않고 **차이만 더한다.** 그래야 셀 때와 확정할 때 사이에 생긴 출고·입고가 지워지지 않는다. 화면에는 "세는 동안 이 품목은 처리하지 마세요"라고 안내한다.

### 데이터 (V7)

```
stock_count       id, store_id, warehouse_id, status(OPEN|COMPLETED|CANCELED), memo,
                  created_by, created_at, completed_by, completed_at, updated_at, version
                  부분 유니크 (warehouse_id) WHERE status='OPEN'
stock_count_line  id, count_id, item_id, counted_qty NUMERIC(12,3) >= 0, book_qty NUMERIC(12,3),
                  counted_by, counted_at, UNIQUE(count_id, item_id)
stock_ledger.reason CHECK에 'COUNT' 추가 (V4와 같은 방식으로 DROP/ADD)
```

- 원장의 `ref_type='STOCK_COUNT'`, `ref_id`는 실사 id. 문서 기반 원장이므로 `/reverse`는 불가하다(기존 규칙). 잘못 확정했으면 다시 실사한다.
- 수불부에서는 기존 "조정" 열에 들어간다(변경 없음).

### API

| 경로 | 권한 | 비고 |
| --- | --- | --- |
| `POST /api/stock-counts` `{warehouseId, memo}` | 전체 | OPEN 생성. 진행 중 실사가 있으면 409 `COUNT_ALREADY_OPEN`, 비활성 창고 409 |
| `GET /api/stock-counts?warehouseId=&status=` | 전체 | 최신순 20건, 창고 이름·줄 수·차이 있는 줄 수 |
| `GET /api/stock-counts/{id}` | 전체 | 줄: 품목·단위·센 수량·`book_qty`·차이·처리자 |
| `PUT /api/stock-counts/{id}/lines/{itemId}` `{countedQty}` | 전체 | OPEN만. 덮어쓰기라 같은 요청을 다시 보내도 결과가 같아서 Idempotency-Key 없음. 비활성 품목은 409 |
| `DELETE /api/stock-counts/{id}/lines/{itemId}` | 전체 | OPEN만. 잘못 넣은 줄 빼기 |
| `POST /api/stock-counts/{id}/complete` | OWNER·MANAGER | Idempotency-Key 필수. `applyAll`로 한 트랜잭션. 차이를 빼다가 가용이 모자라면 409 `INSUFFICIENT_STOCK`(전체 롤백) |
| `POST /api/stock-counts/{id}/cancel` | OWNER·MANAGER | OPEN만 |

- 허용되지 않는 상태 전이는 409 `INVALID_COUNT_STATUS`.
- 동시 변경은 `@Version`으로 409 `COUNT_CONFLICT`. 확정과 줄 입력이 겹치면 늦은 쪽이 실패한다.
- 확정 권한을 OWNER·MANAGER로 둔 이유(Claude 판단): 정정과 같은 무게의 재고 변경이라서.

### 화면 (휴대폰 우선)

- 메뉴에 **재고 실사**를 둔다.
- 진행 중인 실사 화면은 작업 창고의 현재고 목록을 보여 준다.
  - 줄마다 장부 수량과 "센 수량" 입력칸이 있고, 입력하면 바로 저장한다.
  - 센 줄은 차이를 색과 글자로 함께 보여 준다(+초록, −빨강, 0은 "일치").
  - 위쪽에 검색(바코드 포함)과 "안 센 품목만" 필터를 둔다.
- 확정할 때는 ConfirmSheet에 "차이 N개 품목: 원두 B −0.5kg …" 요약을 띄운다.

---

## 2. 바코드

### 데이터·API (V7에 함께)

- `item.barcode VARCHAR(50)` (NULL 허용), 부분 유니크 `(store_id, barcode) WHERE barcode IS NOT NULL`.
  - 중복이면 409 `DUPLICATE_BARCODE`.
- 품목 등록·수정 요청에 `barcode`를 받는다.
  - 수정 시 `null`은 변경 없음, `""`는 지우기(Claude 판단, 기존 "null=변경 없음" 규칙 유지).
- 현재고·품목 검색 `keyword`는 이름·SKU에 더해 **바코드와 정확히 같을 때**도 맞는다.

### 화면

- 품목 고르기(StockPicker·ItemPicker)와 실사 검색칸 옆에 **📷 스캔** 버튼을 둔다.
  - 브라우저 내장 `BarcodeDetector` + 카메라(`getUserMedia`)로 읽는다.
  - 읽은 값을 검색어로 넣고, 결과가 정확히 1개면 바로 고른다.
- 지원하지 않는 브라우저에서는 스캔 버튼을 숨긴다(아이폰 사파리 등).
- USB·블루투스 스캐너는 키보드처럼 입력하고 Enter를 친다. 그래서 검색칸에서 **Enter + 결과 1개면 바로 고르기**를 둔다. 이건 모든 브라우저에서 동작한다.
- **카메라 제약**: 카메라는 HTTPS나 localhost에서만 열린다. 로컬 시연에서 휴대폰으로 `http://192.168…`에 접속하면 스캔 버튼이 안 보인다. 배포(HTTPS) 후에는 동작한다. 화면 확인은 PC 크롬(localhost)으로 한다.

---

## 3. CSV 일괄 등록

### 파일 형식

- 첫 줄은 머리글이다. 열 이름으로 찾으므로 순서는 자유다.
  - 필수: `SKU`, `이름`, `단위`
  - 선택: `분류`, `바코드`, `초기재고`
- 화면에서 **양식 내려받기**(UTF-8 BOM 예시 2줄)를 제공한다.
- **인코딩**: 한국어 엑셀의 "CSV(쉼표로 분리)"는 CP949로 저장된다. 그래서 UTF-8로 엄격하게 읽어 보고, 실패하면 MS949로 다시 읽는다(Claude 판단). BOM은 무시한다.
- 따옴표 규칙은 RFC 4180, 줄 수는 최대 1000.

### API

| 경로 | 권한 | 비고 |
| --- | --- | --- |
| `POST /api/items/import/preview` multipart `file`, `warehouseId`(초기재고가 있을 때 필수) | OWNER·MANAGER | 저장 없음. 줄마다 `{line, sku, name, status: NEW·EXISTS·ERROR, errors[]}` + 합계 |
| `POST /api/items/import` (같은 입력) | OWNER·MANAGER | Idempotency-Key 필수. 서버가 다시 검증해서 ERROR가 하나라도 있으면 400 `IMPORT_INVALID`(미리보기와 같은 본문). 없으면 NEW 줄만 품목 생성 + 초기재고가 있으면 `ADJUSTMENT/OPENING` 원장. 한 트랜잭션 |

- **검증 항목**: 필수 칸, 길이(SKU 50·이름 100·단위 20·분류 50·바코드 50), 파일 안 SKU 중복, 바코드 중복(파일 안·기존 품목), 초기재고는 0 이상 숫자·소수 셋째 자리까지.
- 이미 있는 SKU는 EXISTS(건너뜀)다. 그 줄의 초기재고도 무시하고, 미리보기에 그렇게 표시한다.
- 멱등성 지문은 파일 내용의 SHA-256 + warehouseId.

### 화면

- 품목 화면에 **CSV로 등록** 버튼을 둔다(PC 위주).
- 파일 선택 → (초기재고 열이 있으면) 창고 선택 → 미리보기 표를 보여 준다.
  - 오류 줄은 빨간 배경에 사유를 적는다.
  - 오류가 없을 때만 **N개 등록** 버튼을 누를 수 있다.

---

## 4. 권장 발주 수량

### 계산 (Claude 판단, 화면에 근거를 그대로 보여 준다)

```
하루 평균 사용량 = 최근 기간 (출고 + 폐기 + 이동출고) 순합계 ÷ 기간 일수
  기간 = 최근 28일. 단 (품목, 창고)의 첫 원장이 그보다 늦으면 그날부터(최소 7일)
  정정 행도 합계에 들어간다(상계)
목표 = 하루 평균 × (공급처 리드타임 + 7일) + 안전재고
권장 = 올림(목표 − (가용 + 이동중 + 진행 중 발주 남은 수량)), 0 미만이면 0
```

- "+7일"은 다음 발주까지 버틸 양이다. 주 1회 발주를 가정한 고정값이다.
- 진행 중 발주는 ORDERED·PARTIALLY_RECEIVED만 센다. DRAFT는 지금 작성 중인 발주서와 겹치므로 뺀다.
- 기간 안에 사용 기록이 없으면 권장 수량은 `null`이고, 화면에 "사용 기록 부족"으로 표시한다.
- 올림은 정수 단위다. kg 품목도 정수로 제안한다.

### API

`GET /api/purchase-orders/suggestions?warehouseId=&supplierId=&itemIds=1,2,3` (OWNER·MANAGER)

- 응답: `[{itemId, dailyUsage, days, leadTimeDays, safetyStock, available, inTransit, onOrder, suggestedQty}]`
- 리드타임은 `supplierId`의 공급처 값을 쓴다. 없으면 그 (품목, 창고) 정책의 공급처, 그것도 없으면 0이다.
- 품목은 최대 100개다.
- 사용량은 원장에서 `(item_id, warehouse_id, occurred_at)` 범위로 집계한다. 기존 인덱스를 쓰고, 새 인덱스는 만들지 않는다. 필요하면 구현 때 실행 계획으로 확인한다.

### 화면

- **발주서 작성·수정**: 줄마다 수량 칸 아래에 "권장 12 (하루 1.5 × 9일 + 안전 5 − 보유 7)"를 보여 주고, **권장 수량 채우기** 버튼(전체 줄)을 둔다.
- **품목 상세의 창고별 정책 표**: "권장" 열을 추가하고, 정책의 공급처 기준으로 계산한다.

---

## 구현 순서 · 확인

1. **실사**: V7(실사 테이블·COUNT 사유·barcode 컬럼을 한 파일로) → 백엔드 + 테스트 → 화면.
2. **바코드**: 백엔드 검색·DTO + 테스트 → 스캔 버튼·Enter 선택.
3. **CSV**: 파서(인코딩 판별 포함) 단위 테스트 → 미리보기·등록 통합 테스트 → 화면.
4. **권장 수량**: 계산 통합 테스트(기간 7일 하한, 정정 상계, DRAFT 제외, 기록 없음) → 화면.

각 기능이 끝날 때마다 `./gradlew test`·`npm run build`·`npm run check`, 브라우저 확인, CLAUDE.md 갱신, 커밋을 한다.

## Claude 판단 모음

- 실사는 차이만 더하기.
- 확정 권한은 OWNER·MANAGER, 원장은 `ref_type=STOCK_COUNT`.
- 바코드 수정 시 `""`는 지우기.
- CSV 인코딩은 UTF-8 → MS949 순서로 시도, 최대 1000줄.
- 권장 수량 공식(28일·최소 7일·+7일·DRAFT 제외·정수 올림).
- 새 브랜치 `feature/extensions`.
