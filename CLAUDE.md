# 재고노트 (StockLedger)

소상공인용 발주·재고 관리 미니 ERP. 백엔드 포트폴리오 목적, 1인 개발.
전체 기획: [PLANNING.md](PLANNING.md) · 단계별 설계: `docs/superpowers/specs/`

## 작업 규칙 (Claude가 반드시 지킬 것)

- **이 파일을 항상 최신으로 유지한다.** 기능·구조·규칙·결정이 바뀌는 작업을 마칠 때마다 이 파일의 해당 절과 "진행 상황"을 같은 커밋에서 갱신한다.
- 기획을 한 단계씩 진행한다: 설계(brainstorming) → 사용자 승인 → 계획(writing-plans) → 구현.
- 사용자가 골라야 할 선택지가 생기면 임의로 정하지 말고 물어본다. Claude가 정한 사소한 결정은 설계 문서에 "Claude 판단"으로 표시한다.
- 응답과 문서는 한국어로 쓴다.

## 핵심 원칙

- 재고 수량은 `stock_ledger`(추가 전용 이력)와 `stock_balance`(현재값)에만 존재한다. 수량을 직접 수정하는 API는 만들지 않는다.
- 테넌트 격리: storeId는 오직 JWT에서 가져와 모든 조회에 명시적으로 적용한다(`findByIdAndStoreId`). 다른 매장 리소스는 404.
- 수량은 소수점 허용: DB `NUMERIC(12,3)`, Java `BigDecimal`.
- 삭제 대신 `active=false` 비활성화.
- 테스트는 Testcontainers PostgreSQL로만 돌린다(H2 금지).

## 결정 기록

| 날짜 | 결정 |
| --- | --- |
| 2026-12-06 | 화면(React)은 MVP API 완성 후 별도 단계에서 |
| 2026-12-06 | 가입 = 매장 + OWNER 생성, OWNER가 MANAGER/STAFF 직접 등록 (초대 링크는 확장) |
| 2026-12-06 | STAFF도 재고 변동 등록 가능, 원장 처리자를 사장이 조회·필터할 수 있게 (2단계) |
| 2026-12-06 | 테넌트 격리는 storeId 명시 적용 방식(A) |
| 2026-12-06 | 수량 타입 소수점 허용(NUMERIC(12,3)) |

## 진행 상황

- [ ] 1단계 기반 — 설계 승인(2026-12-06), 구현 계획 작성 완료 ([계획](docs/superpowers/plans/2026-12-06-foundation.md)) ([설계](docs/superpowers/specs/2026-12-06-foundation-design.md))
- [ ] 2단계 재고 코어
- [ ] 3단계 발주·이동
- [ ] 4단계 조회·배포
- [ ] 화면(React)

## 구조 · 실행

(1단계 구현 후 채움)
