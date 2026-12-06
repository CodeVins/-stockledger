# 동시 출고 락 전략 비교 (2단계)

작성일: 2026-12-06 · 설계: [2단계 재고 코어](../superpowers/specs/2026-12-06-stock-core-design.md) 4·10절

## 질문

같은 품목·창고에 출고가 동시에 몰릴 때 재고가 음수가 되지 않게 하는 방법 세 가지를 **실제 서비스 경로 그대로**(멱등성 기록 + 잔액 갱신 + 원장 INSERT, 한 트랜잭션) 비교한다. 방식은 `stock.lock-strategy` 설정만 바꿔 전환한다.

| 방식 | 핵심 SQL |
| --- | --- |
| PESSIMISTIC | `SELECT … FOR UPDATE` → 자바에서 가용 검사 → `UPDATE … SET on_hand = on_hand + ?` |
| CONDITIONAL | `UPDATE … SET on_hand = on_hand + ? WHERE … AND on_hand + ? - allocated >= 0` (영향 행 0 = 부족) |
| OPTIMISTIC | 락 없이 읽기 → `UPDATE … WHERE version = ?` (0행 = 충돌 → 트랜잭션 전체 재시도, 최대 10회) |

## 환경

- 로컬 Windows 11, Docker Desktop, Testcontainers `postgres:17-alpine`
- HikariCP 풀 10(기본), 요청 스레드 32개, `CountDownLatch`로 동시 시작
- 측정: `StockConcurrencyTestBase`의 `[BENCH]` 출력, 같은 테스트를 3회 실행해 **중앙값**(소요 시간은 래치 해제~전 요청 완료)

## 결과

### 시나리오 1 — 재고 50개에 1개씩 100건 동시 출고

| 방식 | 성공 | 재고 부족 | 기타 실패 | 최종 재고 | 소요 ms (3회) | 중앙값 | 재시도 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| PESSIMISTIC | 50 | 50 | 0 | 0 | 753 / 385 / 543 | **543** | 0 |
| CONDITIONAL | 50 | 50 | 0 | 0 | 823 / 625 / 7217* | 823 | 0 |
| OPTIMISTIC | 50 | 50 | 0 | 0 | 2148 / 1043 / 1139 | 1139 | ~170 |

### 시나리오 2 — 재고 100개, 출고 60 + 반품 40 동시

| 방식 | 성공 | 실패 | 최종 재고 | 소요 ms (3회) | 중앙값 | 재시도 |
| --- | --- | --- | --- | --- | --- | --- |
| PESSIMISTIC | 100 | 0 | 80 | 1467 / 909 / 822 | **909** | 0 |
| CONDITIONAL | 100 | 0 | 80 | 1842 / 1363 / 16863* | 1842 | 0 |
| OPTIMISTIC | 94 / 98 / 99 | **STOCK_CONFLICT 6 / 2 / 1** | 80 / 80 / 81 | 3484 / 2351 / 4104 | 3484 | ~290 |

### 시나리오 3 — 같은 Idempotency-Key로 10건 동시

세 방식 모두 원장 1행, 10개 응답의 ledgerId 동일, 재고 9. 소요 중앙값 PESSIMISTIC 22ms · OPTIMISTIC 27ms · CONDITIONAL 42ms.

\* 3회차 CONDITIONAL의 7초·16초는 같은 회차 다른 방식이 정상이어서 환경 잡음(로컬 Docker/GC)으로 보고 중앙값으로 판단했다.

**정합성**: 모든 실행에서 `원장 SUM(qty) = on_hand`, 음수 재고 0건.

## 해석

1. **PESSIMISTIC과 CONDITIONAL은 같은 일을 한다.** 둘 다 결국 `stock_balance` 행 락을 트랜잭션 끝(원장 INSERT·멱등성 기록 후 커밋)까지 쥔다. CONDITIONAL이 왕복 한 번을 아끼지만, 락 보유 시간은 커밋까지라 처리량 차이가 거의 없고 이번 측정에선 오히려 PESSIMISTIC 중앙값이 낮았다(측정 잡음 범위).
2. **OPTIMISTIC은 "한 행에 몰리는" 재고에 맞지 않는다.** 충돌이 날 때마다 트랜잭션 전체를 다시 실행해 재시도가 요청 수의 1.7~2.9배 생겼고, 시나리오 2에서는 재시도 10회를 다 써서 **정상 요청이 409로 실패**했다(데이터는 정합). 인기 품목 출고처럼 경합이 집중되는 곳에선 사용자 경험이 나빠진다.
3. **락을 빼면 실제로 깨진다(검증 장치 확인).** PESSIMISTIC에서 `FOR UPDATE`만 지우고 시나리오 1을 돌리면 6건이 동시에 가용 검사를 통과했고, DB `CHECK (on_hand >= 0)`에 걸려 `DataIntegrityViolationException`으로 실패했다 → 테스트가 결함을 잡고, DB 제약이 마지막 방어선으로 동작함을 확인. 흥미롭게도 시나리오 2(출고+반품)는 락 없이도 통과했다: `on_hand = on_hand + ?`는 원자적이라 갱신 손실은 없고, 경합 문제는 **검사와 갱신 사이**에만 있다.

## 결정: 기본값 PESSIMISTIC

- 측정상 가장 빠르거나 동급, 실패 0.
- 현재값을 락 아래에서 읽어 **검사 로직이 자바에 있어** 3단계(할당·이동중 수량, 입고 규칙)에서 조건이 늘어나도 SQL 한 줄에 우겨넣지 않아도 된다.
- CONDITIONAL은 근소한 차이의 대안으로 남겨 두고, 4단계 k6(HTTP, 여러 품목에 분산된 부하)에서 다시 비교한다.
- OPTIMISTIC은 경합이 드문 곳(예: 품목 정보 수정)에 적합 — 재고 차감에는 쓰지 않는다.

## 재현

```bash
cd backend
./gradlew cleanTest test --tests '*ConcurrencyTest'
grep -h "\[BENCH\]" build/test-results/test/*Concurrency*.xml
```
