# 3-2단계 설계: 재고 이동 (요청 · 출발 · 도착)

작성일: 2026-12-08 · 상위 기획: [PLANNING.md](../../../PLANNING.md) · 이전: [3-1단계 발주](2026-12-06-purchasing-design.md)

## 1. 의도

창고 → 매장, 매장 → 매장처럼 같은 매장(테넌트) 안의 창고 사이로 재고를 옮긴다. 소상공인 기준으로는 "본점 창고에서 1호점으로 원두 10kg 보냄"이 전형적인 장면이다.
포트폴리오 포인트:
- 기획서의 수량 구분(실재고 / 할당 / 가용 / 이동중)을 처음으로 실제 동작하게 만든다. 지금 `allocated`, `in_transit`은 항상 0이다.
- **보존 법칙**: 이동 전후로 "모든 창고의 실재고 합 + 이동중 합"은 손실분만큼만 줄어든다. 이 식을 테스트로 증명한다.
- 재고 변경 경로가 하나뿐이라는 원칙을 지키면서 세 수량을 바꾸도록 넓히고, 2단계 락 전략 비교가 그대로 유효함을 회귀 테스트로 보인다.

## 2. 목표 / 비목표 / 실패 조건

**목표**: 이동 요청(할당) → 출발(출발 창고 반출, 도착 창고 이동중 증가) → 도착(받은 수량 입고, 모자란 만큼 이동 손실 기록), 요청 상태 취소, 목록·상세 조회.

**비목표**: 여러 번 나눠 도착(부분 도착), 출발 수량을 요청과 다르게 보내기, 출발 후 취소(반송), 매장(테넌트) 간 이동, 이동 승인 절차, 알림.

**실패 조건**
- 요청 후 출발 전에 출발 창고의 출고가 할당분까지 가져가 출발할 때 재고가 모자란다.
- 출발·도착 후 "실재고 합 + 이동중 합"이 손실분 외의 이유로 달라진다.
- 같은 이동을 두 번 출발·도착 처리해 원장이 두 번 쌓인다.
- 반대 방향 이동 두 건이 동시에 출발해 교착(deadlock)으로 500이 난다.
- 원장 합계와 실재고가 어긋난다(4단계 정합성 배치가 잡아낼 불일치가 생긴다).

## 3. 결정 사항

| 항목 | 결정 | 누가 |
| --- | --- | --- |
| 도착 수량 차이 | 줄별 받은 수량(0 ≤ 받은 ≤ 보낸) 입력, 모자란 만큼은 원장에 이동 손실로 기록하고 이동중에서 뺌 (B) | 사용자 |
| 재고 확보 시점 | 요청 시 출발 창고 `allocated` 증가(가용 감소), 출발 시 할당·실재고 함께 감소, 요청 취소 시 할당 해제. 가용 부족이면 요청 409 (A) | 사용자 |
| 구현 방식 | 재고 변경 경로를 세 수량(실재고·할당·이동중) 증감으로 넓히고, 락 전략 3종이 한 UPDATE로 처리 (1번) | 사용자 |
| 이동중 수량 위치 | **도착 창고** 잔액 행의 `in_transit`("들어올 예정") | Claude 판단 |
| 손실 원장 표현 | 도착 창고에 TRANSFER_IN(+보낸 수량) 후 ADJUSTMENT/TRANSIT_LOSS(−손실) 두 행 | Claude 판단 |
| 권한 | 요청·출발·도착 전체(STAFF 포함, 2단계 결정과 같음), 취소 OWNER·MANAGER | Claude 판단 |
| 자동 발주 기준 | 가용 + 이동중 < 안전재고로 변경(이동 오는 중인 매장에 중복 발주 방지) | Claude 판단 |

## 4. 접근 방식 비교 (재고 변경 경로)

| 방식 | 장점 | 단점 |
| --- | --- | --- |
| **1. 경로를 세 수량으로 넓힘 (선택)** | "잔액 SQL은 락 전략에만" 원칙 유지, 할당 시 가용 검사가 기존 락 안에서 일어나 동시 출고와 안전, 2단계 비교 유효 | 전략 3종 수정, 2단계 동시성 테스트 회귀 확인 필요 |
| 2. 이동 서비스가 할당·이동중만 별도 SQL | 전략 무수정 | 잔액 변경 경로가 둘, 할당 시 가용 검사를 전략 밖에서 따로 증명해야 함, CLAUDE.md 원칙 위반 |
| 3. 이동중은 저장 안 하고 이동 문서에서 계산 | 컬럼 하나 덜 씀 | `in_transit` 컬럼이 놀고, 현재고·정합성 조회마다 집계 필요 |

## 5. 재고 변경 경로 확장

- `StockChange`가 `delta` 하나 대신 **세 증감**(onHand, allocated, inTransit)을 담는다. 기존 생성자(실재고 증감 하나)는 그대로 두어 2단계·3-1 호출부를 바꾸지 않는다.
- `StockLockStrategy.apply(itemId, warehouseId, BalanceDelta)` — 세 컬럼을 한 UPDATE로 더한다.
  - 가용 검사: `(on_hand + dOnHand) − (allocated + dAllocated) < 0`이면 409 `INSUFFICIENT_STOCK`. 증감 결과 가용이 줄지 않는 변경(출발: 실재고 −q, 할당 −q)은 항상 통과한다.
  - `in_transit ≥ 0`, `allocated ≥ 0`은 기존 DB CHECK(`ck_balance_non_negative`)가 최후 방어선.
- **원장은 실재고가 바뀔 때만** 남긴다. 할당·이동중만 바뀌는 변경(요청·취소, 출발 시 도착 창고)은 원장 행 없이 잔액만 바꾼다. → "원장 합계 = 실재고"가 계속 성립.
- **교착 방지**: 한 트랜잭션에서 여러 잔액 행을 바꿀 때 `(item_id, warehouse_id)` 순으로 정렬해 적용한다(출발은 출발·도착 두 창고의 여러 품목을 건드림). 이 규칙을 `StockService`에 여러 변경을 한 번에 적용하는 메서드로 두어 호출부가 순서를 신경 쓰지 않게 한다.
- 이동 문서에서 생긴 원장은 `ref_type = TRANSFER`, `ref_id = transfer.id` → 3-1에서 만든 규칙대로 정정 불가(409 `REVERSE_NOT_ALLOWED`).

## 6. 상태 전이와 규칙

```
REQUESTED ──ship──▶ SHIPPED ──receive──▶ RECEIVED
    │
    └──cancel──▶ CANCELED
```

재고를 바꾸는 POST(요청·출발·도착·취소)는 모두 `Idempotency-Key` 필수. 다른 매장의 이동은 404 `TRANSFER_NOT_FOUND`, 허용 상태가 아니면 409 `INVALID_TRANSFER_STATUS`. 이동 문서에 `@Version`, 동시 상태 변경은 늦은 쪽 409 `TRANSFER_CONFLICT`(재시도 없음).

| 동작 | API | 권한 | 허용 상태 | 잔액·원장 |
| --- | --- | --- | --- | --- |
| 요청 | `POST /api/transfers` `{fromWarehouseId, toWarehouseId, memo?, lines:[{itemId, qty}]}` | 전체 | — | 줄마다 출발 창고 allocated +qty(가용 부족 409 `INSUFFICIENT_STOCK`). 원장 없음. 출발 ≠ 도착(400), 두 창고·품목 매장 소속(404)·활성(409 `INACTIVE_TARGET`), 줄 1~100, 같은 품목 중복 400, 수량 규칙은 2단계와 같음. 201 상세 |
| 출발 | `POST /api/transfers/{id}/ship` | 전체 | REQUESTED | 줄마다 출발 창고 on_hand −qty·allocated −qty + 원장 TRANSFER_OUT(−qty), 도착 창고 in_transit +qty(원장 없음). 요청 수량 그대로 보냄. 비활성이 된 품목·창고도 허용(이미 확보된 물건) |
| 도착 | `POST /api/transfers/{id}/receive` `{lines:[{lineId, receivedQty}], memo?}` | 전체 | SHIPPED | 모든 줄을 정확히 한 번씩 보내야 함(빠지거나 중복이면 400). 0 ≤ receivedQty ≤ qty(초과 400 `RECEIVED_EXCEEDS_SHIPPED`). 도착 창고: on_hand +qty·in_transit −qty + 원장 TRANSFER_IN(+qty), 손실(qty − received) > 0이면 on_hand −손실 + 원장 ADJUSTMENT/TRANSIT_LOSS(−손실). 줄에 received_qty·lost_qty 기록. 비활성이 된 품목·창고도 허용(물건은 이미 이동 중) |
| 취소 | `POST /api/transfers/{id}/cancel` | OWNER·MANAGER | REQUESTED | 줄마다 출발 창고 allocated −qty. 원장 없음 |
| 목록 | `GET /api/transfers?status=&fromWarehouseId=&toWarehouseId=&page=&size=` | 전체 | | 최신순, 기본 20건, 창고 이름·줄 수·손실 여부 |
| 상세 | `GET /api/transfers/{id}` | 전체 | | 줄(품목 sku·이름, qty, receivedQty, lostQty), 요청·출발·도착·취소 시각과 처리자 이름 |

현재고 조회(`GET /api/stocks`)는 이미 `allocated`·`available`·`inTransit`을 돌려준다 → 화면 변경 없이 이동 상태가 보인다. 도착 창고에 정책·재고 기록이 없어도 출발 시 잔액 행이 생겨(`ensureBalance`) 목록에 나온다.

**자동 발주 연동(Claude 판단)**: `AutoReorderService` 후보 조건을 `가용 + 이동중 < 안전재고`로 바꾼다. 이동이 오는 중인 매장에 자동 발주 초안이 중복으로 생기지 않게. 요청만 된(출발 전) 이동은 반영하지 않는다(아직 출발 창고 재고).

## 7. 데이터 모델 (Flyway V4)

| 테이블 | 컬럼 | 제약 |
| --- | --- | --- |
| transfer | id, store_id, from_warehouse_id, to_warehouse_id, status, memo, requested_by, requested_at, shipped_by, shipped_at, received_by, received_at, canceled_by, canceled_at, version, created_at, updated_at | status CHECK 4종, CHECK from ≠ to, 인덱스 (store_id, status, created_at) |
| transfer_line | id, transfer_id, item_id, qty, received_qty, lost_qty | UNIQUE (transfer_id, item_id); qty > 0; received_qty·lost_qty는 도착 전 NULL, 도착 후 ≥ 0이고 received + lost = qty |
| stock_ledger | reason CHECK에 `TRANSIT_LOSS` 추가 | 기존 CHECK 제약을 교체(기존 마이그레이션 수정 금지) |

## 8. 테스트

- 상태 전이 표 전부(허용·거부), 권한(STAFF 요청·출발·도착 201, 취소 403), 교차 매장 404, 입력 검증(같은 창고, 중복 품목, 빠진 줄).
- 요청: allocated 증가·가용 감소, 가용 부족 409, 요청 후 출고가 할당분을 가져가지 못함(409).
- 출발: 출발 창고 on_hand·allocated 감소, 원장 TRANSFER_OUT(ref TRANSFER), 도착 창고 in_transit 증가·잔액 행 생성.
- 도착: 전량(손실 0) / 일부 손실 / 전량 손실(received 0) 각각에서 on_hand·in_transit·원장(TRANSFER_IN, TRANSIT_LOSS)·줄 기록 확인, 초과 400.
- **보존 법칙**: 요청·출발·도착 각 단계 후 해당 품목의 "모든 창고 on_hand 합 + in_transit 합" = 처음 − 누적 손실.
- **원장 합 = on_hand**: 이동이 끝난 뒤 출발·도착 창고 모두.
- 같은 키 재요청 1회, 다른 키로 동시에 출발 2건 → 하나 409, 원장 중복 없음.
- **교착 없음**: A→B, B→A 이동(같은 두 품목)을 동시에 여러 번 출발 → 모두 성공 또는 비즈니스 409, 500 없음.
- 이동 원장 정정 시도 409 `REVERSE_NOT_ALLOWED`.
- 락 전략 3종: 세 수량 증감 단위 테스트를 전략별로, **2단계 동시 출고 테스트 전체 회귀 통과**, 요청(할당)과 출고가 동시에 몰려도 가용이 음수가 되지 않음.
- 자동 발주: 이동중 수량이 있는 매장은 미달로 보지 않음.

## 9. 완료 기준

`./gradlew test` 통과, Swagger로 요청 → 출고 시도(할당분 보호 확인) → 출발 → 일부 손실 도착 → 현재고에서 수량 구분 확인 시연 가능, CLAUDE.md 갱신.

## 10. 구현자에게 맡기는 것 (Claude 판단)

- 목록 기본 20건, 최신순 고정(발주서와 같음).
- 도착 요청의 memo는 TRANSFER_IN·TRANSIT_LOSS 원장 memo로도 쓴다.
- TRANSFER_IN은 받은 수량이 0이어도 보낸 수량 전체로 남기고 손실 행으로 상쇄한다(원장에서 "보냄 → 받음 → 잃음"이 한 문서로 이어지도록). 원장 qty는 0이 될 수 없으므로 두 행 모두 0이 아닌 값만 나온다.
- 이동중 수량을 "도착 창고" 행에 두므로, 출발 시 도착 창고에 잔액 행이 없으면 `ensureBalance`로 만든다.
- `ObjectOptimisticLockingFailureException`을 엔티티 종류로 구분해 발주서는 `PO_CONFLICT`, 이동은 `TRANSFER_CONFLICT`로 응답.
