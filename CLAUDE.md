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
- 원장은 DB 트리거(`trg_stock_ledger_append_only`)로 UPDATE·DELETE가 막혀 있다. 잘못된 기록은 정정 행(`reversal_of`)으로 되돌린다. 잔액은 `CHECK on_hand >= 0`.
- 테넌트 격리: storeId는 오직 JWT에서 가져와 모든 조회에 명시적으로 적용한다(`findByIdAndStoreId`). 다른 매장 리소스는 404.
- 수량은 소수점 허용: DB `NUMERIC(12,3)`, Java `BigDecimal`.
- 삭제 대신 `active=false` 비활성화.
- 테스트는 Testcontainers PostgreSQL로만 돌린다(H2 금지).
- 에러는 `BusinessException(ErrorCode)`로 던지고 응답은 `{"code","message"}`. 새 에러는 `ErrorCode` enum에 추가.
- 컨트롤러는 `@AuthenticationPrincipal LoginMember me`로 로그인 사용자(memberId, storeId, role)를 받는다. 권한은 `@PreAuthorize("hasRole('OWNER')")` 식.
- 이메일은 `Member.normalizeEmail`(trim+소문자)로 저장·조회. 로그인 실패는 사유와 무관하게 401 `INVALID_CREDENTIALS`.
- 시각 컬럼은 `TIMESTAMPTZ` ↔ `Instant`(`BaseTimeEntity`의 createdAt/updatedAt).

## 결정 기록

| 날짜 | 결정 |
| --- | --- |
| 2026-12-06 | 화면(React)은 MVP API 완성 후 별도 단계에서 |
| 2026-12-06 | 가입 = 매장 + OWNER 생성, OWNER가 MANAGER/STAFF 직접 등록 (초대 링크는 확장) |
| 2026-12-06 | STAFF도 재고 변동 등록 가능, 원장 처리자를 사장이 조회·필터할 수 있게 (2단계) |
| 2026-12-06 | 테넌트 격리는 storeId 명시 적용 방식(A) |
| 2026-12-06 | 수량 타입 소수점 허용(NUMERIC(12,3)) |
| 2026-12-06 | 입고·공급처 반품은 3단계(발주서와 함께). 2단계는 초기재고·출고·고객반품·폐기·정정 |
| 2026-12-06 | 동시성: 비관적 락/조건부 UPDATE/낙관적 락을 운영 코드에 모두 두고 설정으로 전환해 비교(접근 A) |
| 2026-12-06 | 재고를 바꾸는 POST는 Idempotency-Key 필수, 정정은 OWNER·MANAGER만 |
| 2026-12-06 | 초기재고를 잘못 넣으면 정정 후 재등록 허용(정정 쌍만 남은 경우) |
| 2026-12-06 | 3단계를 3-1 발주, 3-2 재고 이동으로 분할. 부분 입고는 CLOSED로 마감 가능. 배치는 Spring Batch |
| 2026-12-06 | 기본 락 전략 PESSIMISTIC (비교 결과: [docs/benchmarks/2026-12-stock-lock-comparison.md](docs/benchmarks/2026-12-stock-lock-comparison.md)). OPTIMISTIC은 한 행 집중 경합에서 재시도 소진 409 발생 |
| 2026-12-08 | 재고 이동: 도착 수량 입력·차이는 이동 손실(TRANSIT_LOSS) 기록, 요청 시 출발 창고 할당, 재고 변경 경로를 실재고·할당·이동중 세 수량으로 확장 |
| 2026-12-08 | 4단계를 4-1 월별 수불부(조회·성능·정합성 배치), 4-2 배포로 분할. 수불부는 수량만(금액 평가는 확장), 월 단위, 월 마감 스냅샷(PLANNING의 일 단위 대신) + 그달 원장 집계, CSV 내려받기 |
| 2026-12-08 | 수불부 성능: 스냅샷으로 기초 계산 시 원장 합계 대비 약 9.6배(413→43ms, 원장 500만 중 대상 50만). 인덱스 `(store_id, occurred_at)`는 스냅샷 경로에 이득이 없어 추가하지 않음 ([docs/benchmarks/2026-12-monthly-report.md](docs/benchmarks/2026-12-monthly-report.md)) |
| 2026-12-14 | 배포는 화면까지 다 만든 뒤에. 화면은 "실제로 쓰는" 기준: 직원은 휴대폰(출고·폐기·반품·입고·이동 받기), 사장은 PC(발주·수불부·기준정보). 출고 입구는 홈 버튼과 현재고 줄 두 군데. 업무용이라 큰 글씨·강한 대비·상태는 색+글자 |
| 2026-12-14 | 로그인 유지: refresh token 대신 요청마다 회원을 DB에서 다시 읽고(비활성 401, 역할은 DB 값) 토큰 수명 7일 (Claude 판단) |
| 2026-12-14 | 매장 전체 처리 내역 `GET /api/ledger`(OWNER·MANAGER)와 인덱스 `idx_ledger_store_time` 추가(V6): 4-1에서 뺀 인덱스지만 이 경로는 매장 원장 최신순 50건이라 필요. 발주서 목록에 `itemNames` |
| 2026-12-19 | 배포(4-2)는 미루고 7단계 편의 기능 먼저(포트폴리오 목적). 출고·폐기·고객 반품 일괄 API는 전부 아니면 전무(한 트랜잭션·키 하나·`applyAll` 정렬 잠금), 서버는 중복 품목 400(합치기는 화면이 담을 때). 최근 품목은 서버 조회(30일·8개, Claude 판단). 앱 설치는 manifest만(서비스 워커 없음) |
| 2026-12-19 | 8단계 로트·유통기한 1단계: 로트 = (품목, 창고, 유통기한), 품목별 `lot_tracked` 표시(재고 0일 때만 전환). 출고는 유통기한 빠른 순·오늘 이전 로트 제외(지난 재고뿐이면 409 `EXPIRED_STOCK_ONLY`), 폐기는 로트 지정 또는 빠른 순(지난 것 포함). 이동·실사는 관리 품목이면 409(2단계). 임박 = 3일(Claude 판단) |
| 2026-12-22 | A5 현재고: 분류 칩(건수 = 현재고 행 수) + 정렬 5가지(이름순 기본·부족한 순·가용 적은 순·유통기한 빠른 순·SKU순)는 서버에서. 부족한 순은 가용÷안전재고 비율(Claude 판단), 보기는 기기 localStorage `stocks.view`에 기억(창고 제외) |
| 2026-12-22 | A4 발주서 인쇄: 공급처에 보내는 주문서, 브라우저 인쇄(서버 PDF 아님). 금액은 단가 있는 줄만, 합계는 모든 줄에 단가가 있을 때만(아니면 "단가 미정 품목 있음"). 매장 정보(대표자·사업자번호·주소·전화)·창고 주소 추가, 부가세 없음. 인쇄는 OWNER·MANAGER, 확정 이후 상태만 |
| 2026-12-25 | B1 단위 환산: 품목마다 묶음 하나(이름·크기)를 두고 발주 줄에 복사(접근 A). 재고·원장·API 수량은 계속 낱개, 묶음 줄의 단가는 묶음 가격. 입고·실사는 묶음+낱개 입력, 권장·자동 발주는 묶음 배수로 올림 |
| 2026-12-25 | 로트 2단계: 이동은 **출발할 때** 유통기한 빠른 순 자동(요청은 수량만), 날짜별 결과를 `transfer_line_lot`에 저장. 출고·이동 요청은 "지나지 않은 로트 합계 ≥ 할당"을 지킴(Claude 판단, 폐기·반품·실사는 예외). 실사는 날짜별, 안 센 날짜는 그대로. CSV는 품목당 날짜 하나. 수불부 로트 열은 넣지 않음 |
| 2026-12-14 | 6단계 확장: 실사는 셀 때의 장부와 비교해 차이만 조정(잠금 없음), CSV는 미리보기 후 전부 or 없음(이미 있는 SKU 건너뜀), 권장 발주 수량은 제안만(자동 발주 불변). 권장 공식의 28일·최소 7일·+7일은 Claude 판단 |

## 진행 상황

- [x] 1단계 기반 — 구현·최종 리뷰 반영 완료 2026-12-06, 테스트 63개 통과 (main 병합, GitHub: CodeVins/-stockledger) ([설계](docs/superpowers/specs/2026-12-06-foundation-design.md), [계획](docs/superpowers/plans/2026-12-06-foundation.md))
- [x] 2단계 재고 코어 — 구현 완료 2026-12-06 (리뷰 반영 완료, 테스트 139개) ([설계](docs/superpowers/specs/2026-12-06-stock-core-design.md), [계획](docs/superpowers/plans/2026-12-06-stock-core.md))
- [x] 3-1단계 발주 — 구현 완료 2026-12-08, 테스트 220개, 로컬 시연 확인, main 병합(최종 리뷰는 자체 검토) ([설계](docs/superpowers/specs/2026-12-06-purchasing-design.md), [계획](docs/superpowers/plans/2026-12-06-purchasing.md))
- [x] 3-2단계 재고 이동 — 구현 완료 2026-12-08, 테스트 287개, 로컬 시연 확인(브랜치 feature/transfer, 최종 리뷰는 자체 검토) ([설계](docs/superpowers/specs/2026-12-08-transfer-design.md), [계획](docs/superpowers/plans/2026-12-08-transfer.md))
- [x] 4-1단계 월별 수불부 — 구현 완료 2026-12-08, 테스트 314개(벤치마크 1개는 `BENCH=1`일 때만), 로컬 시연 확인(브랜치 feature/monthly-report, 최종 리뷰는 자체 검토) ([설계](docs/superpowers/specs/2026-12-08-monthly-report-design.md), [계획](docs/superpowers/plans/2026-12-08-monthly-report.md))
- [ ] 4-2단계 배포 — **다음 작업**. 5·6단계가 main에 병합·푸시됨(2026-12-14, 병합 커밋 746afd2) → 화면까지 다 만든 뒤 배포한다는 조건 충족. 범위: Docker 이미지(백엔드 + 프론트 정적 빌드), GitHub Actions(빌드·테스트·배포), AWS EC2·RDS, Nginx(HTTPS — 카메라 스캔에 필요), README·회고 글(PLANNING.md 7절 그림). 시작 시 설계(brainstorming)부터
- [x] 5단계 화면(React) — 구현 2026-12-14, 백엔드 테스트 320개, 매장 전체 처리 내역(`/activity`)·발주서 품목 이름 추가, 브라우저로 모든 화면 확인(직원: 부분 입고·출고 연타 1회 처리·폐기·이동 요청→출발→도착(손실), 사장: 발주 확정·수불부·품목·안전재고·창고·공급처·직원), main 병합 ([설계](docs/superpowers/specs/2026-12-14-frontend-design.md), [계획](docs/superpowers/plans/2026-12-14-frontend.md))

- [x] 6단계 확장(재고 실사·바코드·CSV 일괄 등록·권장 발주 수량) — 구현 2026-12-14, 백엔드 테스트 353개(1개 BENCH 전용 skip), 브라우저 확인(직원 실사 입력→사장 확정, 바코드 Enter 선택, CP949 CSV 미리보기·등록, 발주서·품목 권장 수량), main 병합(최종 리뷰: 별도 검토자, 지적 3개 수정) ([설계](docs/superpowers/specs/2026-12-14-extensions-design.md), [계획](docs/superpowers/plans/2026-12-14-extensions.md))
- [x] 7단계 편의 기능(여러 품목 한 번에 처리·최근 품목·홈 화면 설치) — 구현 2026-12-19, 백엔드 테스트 372개(1개 BENCH 전용 skip), 브라우저 확인(PC 폭: 최근 품목으로 담기·두 줄 수량 입력 포커스·2품목 출고·연속 출고·창고 바꾸면 목록 비움·더 담기 시트·부족 409에 품목 이름과 전부 롤백), 휴대폰 폭과 홈 화면 설치는 미확인(창이 876px 아래로 안 줄어듦·HTTPS 필요), main 병합 ([설계](docs/superpowers/specs/2026-12-19-convenience-design.md), [계획](docs/superpowers/plans/2026-12-19-convenience.md))
- [x] 8단계 로트·유통기한 1단계 — 구현 2026-12-19, 백엔드 테스트 418개(1개 BENCH 전용 skip), 브라우저 확인(직원, PC 폭: 입고를 날짜 두 개로 나눠 받기·현재고 "지남" 배지·지난 재고뿐일 때 출고 409 안내와 폐기 링크·출고가 빠른 로트부터(원장 유통기한 칸)·홈 카드에서 로트 고른 채 폐기). 품목 관리 표시 잠김은 API로만 확인, 최종 리뷰(별도 검토자): 표시 전환 경합·일괄 지난 재고 품목 이름 수정, main 병합(2026-12-19, 푸시 안 함) ([설계](docs/superpowers/specs/2026-12-19-lot-expiry-design.md), [계획](docs/superpowers/plans/2026-12-19-lot-expiry.md))
- [x] 8단계 사소한 점 정리 2026-12-22 — 입고 날짜 나누기(첫 칸 기본 = 남은 주문 − 추가 칸 합, 빈 추가 칸 0, 추가 칸 ✕), 출고 줄에 먼저 나갈 유통기한(`/stocks/{id}/lots`)과 지난 재고 뺀 가용으로 검사, `EXPIRED_STOCK_ONLY` 폐기 링크가 지난 재고 있는 첫 줄을 담아 감. 브라우저 확인(사장, PC 폭: 6+4 날짜별 입고·추가 칸 ✕, 출고 "먼저 01/01"·한도 15(지난 2 제외), 409 후 링크로 폐기에 생크림 담김)
- [x] A4 발주서 인쇄 — 구현 2026-12-22 (브랜치 feature/po-print), 브라우저 확인(사장, PC 폭: 매장 정보 빈 경고·매장 이름만, 내 정보에서 저장 후 보내는 곳, 창고 주소 납품 장소, 단가 일부 빈 → "단가 미정 품목 있음", 0.5×18,333.33=9,167 합계 94,667원, DRAFT·직원은 버튼 없음·직원 주소 직접 입력은 권한 없음). 실제 인쇄 미리보기(Ctrl+P)는 대화상자라 미확인 ([설계](docs/superpowers/specs/2026-12-22-po-print-design.md), [계획](docs/superpowers/plans/2026-12-22-po-print.md))
- [x] A5 현재고 분류 필터·정렬 — 구현 2026-12-22 (브랜치 feature/stock-filter-sort), 브라우저 확인(사장, PC 폭: 칩 합 61 = 건수, 원두 칩 15건, 부족한 순 비율 순, 가용 순 더 보기 후 61줄 정렬·중복 없음, 유통기한 순 지난 로트 먼저, 새로고침 후 분류·정렬 기억, 없어진 분류 기억 → 전체로, 가용 머리 클릭 ▲; 375px iframe에서 페이지 가로 스크롤 없음·칩 줄만 가로 스크롤) ([설계](docs/superpowers/specs/2026-12-22-stock-filter-sort-design.md), [계획](docs/superpowers/plans/2026-12-22-stock-filter-sort.md))
- [x] B1 단위 환산(묶음) — 구현 2026-12-25 (main 병합), 백엔드 테스트 456개(1개 BENCH 전용 skip), 최종 리뷰(별도 검토자): 소수 묶음 권장 채우기 과주문·실사 저장 응답이 이어 친 낱개를 덮는 문제·목록에 없는 품목 입력 모양 수정. 헤드리스 Edge로 확인(사장: 묶음 등록·지우기, 박스 발주·단위 전환 시 비움, 옛 크기 확정 409 → 다시 담아 확정, 인쇄 금액 / 직원 375px: 1박스+11팩 입고, 날짜 두 개, 실사 두 칸 저장 1번·느린 연결). 실제 휴대폰·인쇄 미리보기는 미확인 ([설계](docs/superpowers/specs/2026-12-25-pack-unit-design.md), [계획](docs/superpowers/plans/2026-12-25-pack-unit.md))
- [x] 품목 수정에서 분류 비우면 지우기 2026-12-25 — `""` = 지움(바코드와 같은 규칙). 화면은 이미 `""`를 보내고 있어 서버만 수정
- [x] 로트 2단계(이동·실사·CSV 유통기한) — 구현 2026-12-25 (main 병합), 백엔드 테스트 480개(1개 BENCH 전용 skip), 최종 리뷰(별도 검토자): 실사 화면에서 응답 전에 되돌리거나 비운 값이 서버와 어긋남·"안 센 품목만"이 입력 중인 카드를 없앰·저장 실패한 칸을 빼고 확정됨·도착 줄 상한 수정. 헤드리스 Edge로 확인(직원 375px: 지난 재고 뺀 가용·출발 예상과 확정 날짜·날짜별 도착과 손실·막힘 안내, 실사 날짜별 입력·느린 연결 이어 치기·날짜 추가·지우기 / 사장: 막힌 요청 취소, 실사 확정 창의 날짜, 설정 바뀐 줄 지우기, CSV 오류·등록). 실제 휴대폰은 미확인 ([설계](docs/superpowers/specs/2026-12-25-lot-phase2-design.md), [계획](docs/superpowers/plans/2026-12-25-lot-phase2.md))
- **다음에 이어서 할 일 (2026-12-22 기록, 사용자가 확인한 목록)** — 새 단계는 설계(brainstorming)부터:
  1. 4-2 배포(Docker·GitHub Actions·EC2/RDS·Nginx HTTPS, README·회고) — 미뤄 둠
  - A1~A3·A4·A5는 완료. 원래 목록에 B2 이후가 있었는지는 기록이 없고, 사용자가 위 목록이 맞다고 확인(2026-12-22)
  - main은 origin에 푸시됨(2026-12-25, 로트 2단계 병합까지). 푸시는 사용자 승인 후

**다음에 이어서 볼 것** (리뷰에서 미뤄 둔 사소한 점)
- 3-2: 이동 요청 시 품목 검증이 줄마다 쿼리 1번(최대 100줄) → 일괄 조회로 줄일 수 있음
- 3-2: 요청이 출발 창고 가용을 줄여, 이동 대기 중 출발 창고가 자동 발주 대상이 될 수 있음(설계상 가용 기준)
- 4-1: 성능 비교 데이터는 처리자 1명이라 `idx_ledger_store_member_time`이 유리하게 측정됨 → 직원 다수 데이터로 재측정 여지
- 4-1: CSV 오류 본문이 JSON인 문제는 화면에서 blob을 읽어 메시지로 띄우는 것으로 해결(API는 그대로)
- 6: 실사 확정 원장(reason COUNT)은 정정 버튼을 숨김(서버도 ref_type으로 409)
- 6: 카메라 스캔(`BarcodeDetector`)은 안드로이드 크롬 + HTTPS에서만 동작 → 배포 후 실기기 확인 필요. 윈도우 크롬·아이폰은 스캔 버튼이 숨고, 스캐너·직접 입력 + Enter로 고른다
- 5: 원장 처리자 필터는 직원 목록 API가 OWNER 전용이라 MANAGER에게 숨김
- 5: 비밀번호를 바꿔도 이미 발급된 토큰은 7일간 유효 → 필요하면 `member.token_version` 클레임
- 6: 같은 실사 품목을 두 명이 동시에 처음 입력하면 한 명은 일반 409 `CONFLICT`(유니크 위반) → `COUNT_CONFLICT`로 바꿀 여지
- 6: 실사 "안 센 품목만"은 받은 페이지 안에서만 걸러서, 다음 페이지가 남아도 "모두 셌습니다"가 뜰 수 있음
- 6: CSV 미리보기 중 파일·창고를 바꾸면 늦게 온 응답이 이김(요청 번호로 막을 여지)
- 6: 기간 밖 출고를 기간 안에 정정하면 사용량이 음수 → "기록 부족" 표시(0으로 자르기)
- 6: 바코드·SKU 동시 중복 등록은 DB 유니크로 일반 409(기존 SKU와 같은 방식)
- 6: 권장 문장의 "+7일"(`COVER_DAYS`)이 `format.ts`에 고정, 품목 목록 검색칸 문구가 아직 "이름 또는 SKU"(현재고 검색칸은 A5에서 "품목 이름·SKU·바코드"로 고침)
- 정리: `backend/bin/`(IDE 컴파일 결과물)이 git에 올라가 있음 → `.gitignore`에 `bin/` 추가 + `git rm -r --cached backend/bin`
- A5: 예전 데이터에 분류가 공백뿐(`'  '`)이면 빈 이름 칩이 생기고 "분류 없음"에 안 잡힘 → `nullif(trim(category),'')`로 묶기(지금 쓰기 경로는 모두 trimToNull이라 새로 생기진 않음)
- A5: 유통기한 순 정렬은 최소 유통기한 하위 쿼리를 SELECT·ORDER BY에서 두 번 실행(소규모 매장엔 무관), `readStockView`의 `in` 검사가 `toString` 같은 키도 통과(→ `Object.hasOwn`)
- A4: PDF로 저장하면 파일 이름이 앱 제목("재고노트") → 인쇄 화면에서 `document.title = 발주서_#id`
- A4: 여러 쪽 발주서의 표 머리 반복·쪽 나눔은 실제 인쇄 미리보기로 사람이 확인 필요
- A4: 창고가 `Store.blankToNull`을 빌려 씀(도메인 의존), `@Size`가 trim 전에 검사됨(끝 공백 포함 길이 초과면 400), 줄 금액 정수 계산은 한 줄 약 9×10^10원까지 정확
- B1: 낱개로 저장한 초안 줄은 줄 수정에서 묶음으로 못 바꿈(지우고 다시 담기) → 상세 줄에 품목의 현재 묶음을 내려 주면 해결
- B1: 입고에서 날짜 추가 칸을 ✕로 지울 때, 남은 칸에 잘못된 값이 있었으면 빈칸으로 보이면서 오류가 남음(key가 순번) → 추가 칸에 고정 id
- B1: CSV 일괄 등록에 묶음 열 없음, 재고 이동은 낱개 입력만
- 로트 2단계: 출발 안내와 다른 날짜를 실으면 기록이 어긋남(고치는 화면 없음 → 필요하면 방식 B: 출발 전 날짜별 수정)
- 로트 2단계: 이동 상세의 "지금 출발하면"은 화면 계산(예상) — 확정은 출발할 때 서버가 함
- 로트 2단계: 실사에서 두 명이 같은 품목을 셀 때 상대가 센 줄은 내가 저장하거나 새로고침해야 보임(1단계부터)
- 로트 2단계: 실사 저장 요청 하나가 응답 없이 매달리면 뒤의 저장이 모두 기다림(axios timeout 없음 → 실사 요청에 timeout)
- 로트 2단계: 이동 상세가 줄마다 날짜별 수량을 따로 조회(최대 100번) → `TransferLine.lots`에 `@BatchSize`
- 로트 2단계: 재고를 다 할당한 뒤 날짜가 지나면 이동 요청의 "보낼 수 있는 양"이 음수로 보임(출고 한도 계산 `cart.ts`도 같은 식) → 0으로 자르기
- 로트 2단계: 이동 상세에서 로트 조회가 실패하면 "지금 출발하면" 안내가 말없이 빠짐, CSV 유통기한에 연도 범위 검사 없음(`0207-01-10` 통과)
- 8: 출고 409 후 폐기 링크로 담긴 줄의 "가용"은 출고 화면에서 받은 값 그대로(그사이 바뀌었으면 옛 값, 서버가 다시 검사)
- 8: 폐기 줄에서 로트를 직접 고르면 줄 검사는 여전히 품목 전체 가용과 비교(초과는 서버 409)
- 8: 유통기한 관리 표시를 바꾸기 전 원장 행을 정정하면 `EXPIRY_REQUIRED`·`INVALID_INPUT`(이유가 안 보임)
- 8: "관리 품목 원장 행은 lot_id 필수"는 정합성 배치의 LOT_SUM·LOT_LEDGER로만 간접 확인
- 8: 여러 품목 입고는 요청 줄 순서대로 잠가 동시 입고끼리 교착 여지(3-1부터, 정렬 적용으로 해결 가능)

## 구조 · 실행

```
docker-compose.yml        # 로컬 PostgreSQL 17 (db/user/pw: stockledger)
frontend/                 # Vite + React 19 + TS + Tailwind 4 + react-router + axios (펫케어와 같은 구성, 의존성 추가 금지)
  src/lib/                # api.ts(axios·useApi·usePaged·useKeyedPost), format.ts, types.ts(백엔드 DTO 모양)
  src/components/         # ui.tsx(Button·Badge·Qty 등 가시성 규칙), Pickers.tsx(품목 고르기·Sheet·ConfirmSheet), PackQtyInput.tsx(묶음+낱개 두 칸), Layout.tsx(메뉴·역할)
  src/pages/              # 도메인별 화면
  checks/                 # lib.check.ts(npm run check), seed.mjs(로컬 시연 데이터)
backend/                  # Spring Boot 3.5.16, Java 21, Gradle(Groovy)
  src/main/java/com/stockledger/
    domain/<도메인>/       # 엔티티·Repository·Service·Controller·dto/ 를 도메인별로 묶음
    global/{batch,common,config,exception,idempotency,security}
  src/main/resources/db/migration/   # Flyway (V1__init.sql ...). JPA는 ddl-auto=validate
  src/test/java/com/stockledger/support/  # @IntegrationTest(Testcontainers PG 싱글턴), TestFixtures
```

**실행** (Docker Desktop이 켜져 있어야 함)
- DB: 루트에서 `docker compose up -d`
- 앱: `cd backend && ./gradlew bootRun` → http://localhost:8080
- 테스트: `cd backend && ./gradlew test` (Testcontainers가 `postgres:17-alpine`을 직접 띄움)
- 화면: `cd frontend && npm install && npm run dev` → http://localhost:5173 (`/api`는 8080으로 프록시). 빌드 `npm run build`, 로직 확인 `npm run check`, 시연 데이터 `node checks/seed.mjs`
- 스키마 변경은 새 Flyway 파일(`V2__...sql`)로만. 기존 마이그레이션 수정 금지.

**API 요약 (1단계)** — Swagger UI: http://localhost:8080/swagger-ui.html
| 경로 | 권한 |
| --- | --- |
| `POST /api/auth/signup`, `/login` | 공개 |
| `GET /api/members/me`, `PATCH /api/members/me/password` | 전체 |
| `GET /api/store` · `PATCH /api/store` | 전체 · OWNER (`{name,representative,businessNo,address,phone}`, null=유지 `""`=지움, 형식 검사 없음. 화면은 `/me`의 "매장 정보") |
| `GET·POST /api/members`, `PATCH /api/members/{id}` | OWNER |
| `GET /api/warehouses·suppliers·items`, `GET /api/items/{id}`, `GET /api/items/{id}/policies` | 전체 (품목·현재고 keyword는 이름·SKU 부분 일치 + 바코드 정확히 일치) |
| `POST·PATCH` 창고·공급처·품목, `PUT /api/items/{id}/policies/{warehouseId}` | OWNER·MANAGER (품목 barcode: 매장 내 유니크 409 `DUPLICATE_BARCODE`, PATCH에서 `""`는 지우기. 분류·창고 `address`도 같은 규칙. 품목 묶음 `packName`·`packSize`는 함께만, 둘 다 없으면 유지, `packName:""`만 보내면 지우기, 하나만 오면 400) |

**API 요약 (2단계 재고)** — 재고를 바꾸는 POST는 모두 `Idempotency-Key` 헤더 필수, 201 + `MovementResponse`
| 경로 | 권한 | 원장 |
| --- | --- | --- |
| `POST /api/stocks/opening` | OWNER·MANAGER | ADJUSTMENT/OPENING (+), 정정되지 않은 기록이 없을 때만(잘못 넣었으면 정정 후 재등록) |
| `POST /api/issues` (purpose SALE·USAGE) | 전체 | ISSUE (−) |
| `POST /api/returns` (memo 필수) | 전체 | RETURN_IN (+) |
| `POST /api/disposals` (reason EXPIRED·DAMAGED·OTHER) | 전체 | DISPOSAL (−) |
| `POST /api/issues/batch`·`/disposals/batch`·`/returns/batch` `{warehouseId, purpose·reason·memo, lines:[{itemId,qty}]}` | 전체 | 7단계. 줄 1~100, 한 트랜잭션 전부 아니면 전무, 201 `{lines:[MovementResponse]}`(요청 순서). 중복 품목 400, 가용 부족 409 message에 품목 이름(`InsufficientStockException`의 itemId) |
| `POST /api/ledger/{id}/reverse` (memo 선택) | OWNER·MANAGER | 원래 유형, 반대 부호, CORRECTION, 1회만 |
| `GET /api/stocks?warehouseId=&belowSafety=&keyword=&category=&uncategorized=&sort=` | 전체 | 현재고(잔액 행 기준, 정책 left join). category는 trim 비교, uncategorized와 동시면 400. sort `NAME`(기본)·`SHORTAGE`·`AVAILABLE`·`EXPIRY`·`SKU`, 동점은 창고명·id로 정리 |
| `GET /api/stocks/categories?warehouseId=&belowSafety=&keyword=` | 전체 | A5. 같은 조건에서 trim한 분류별 행 수 `[{category,count}]`, 이름순·null 맨 뒤 (`StockBalanceRepositoryImpl.baseWhere` 공용) |
| `GET /api/stocks/{itemId}/ledger?warehouseId=&from=&to=&memberId=` | 전체 | 원장 최신순, 품목·처리자 이름, reversed, 기본 50건 |
| `GET /api/stocks/recent-items?warehouseId=` | 전체 | 내가 그 창고에서 최근 30일 처리한 활성 품목 최대 8개(`StockRow`), 인덱스 `idx_ledger_store_member_time` |
| `GET /api/ledger?warehouseId=&from=&to=&memberId=` | OWNER·MANAGER | 매장 전체 최근 처리 내역(같은 쿼리에서 품목 조건만 뺌), 인덱스 `idx_ledger_store_time`(V6) |

**API 요약 (3-1단계 발주)** — 상태: DRAFT → ORDERED → PARTIALLY_RECEIVED → RECEIVED, 부분 입고는 CLOSED로 마감, DRAFT·ORDERED는 CANCELED. 허용 안 된 전이 409 `INVALID_PO_STATUS`, 동시 변경은 `@Version` → 409 `PO_CONFLICT`
| 경로 | 권한 | 비고 |
| --- | --- | --- |
| `GET /api/purchase-orders?status=&supplierId=&warehouseId=&autoGenerated=` | 전체 | 최신순, 기본 20건, 공급처·창고 이름·줄 수·`itemNames`(줄 순서, 페이지당 쿼리 1번 추가) |
| `GET /api/purchase-orders/{id}` | 전체 | 줄별 ordered/received/returned/remaining·`unit`, 입고 이력, `supplierContact`·`warehouseAddress`. 인쇄 화면 `/purchase-orders/:id/print`(메뉴 없음, `poAmounts`)이 이것과 `/api/store`로 그림 |
| `POST /api/purchase-orders` | OWNER·MANAGER | DRAFT. 줄 1~100, 같은 품목 중복 400, 비활성 대상 409. 줄 `packSize`(선택) = 화면이 본 묶음 크기: 품목의 현재 값과 다르면 409 `PACK_CHANGED`, `qty`(낱개)가 배수가 아니면 400, null이면 낱개 주문 |
| `PUT /api/purchase-orders/{id}/lines` | OWNER·MANAGER | DRAFT만, 줄 전체 교체(같은 품목은 제자리 수정) |
| `POST /api/purchase-orders/{id}/confirm·cancel·close` | OWNER·MANAGER | 확정 시 활성·묶음 크기 재확인(다르면 409 `PACK_CHANGED`), expectedAt = 오늘(KST) + 리드타임 |
| `POST /api/purchase-orders/{id}/receipts` `{lines:[{lineId,qty}],memo}` | 전체 | Idempotency-Key 필수, 201. 줄마다 원장 RECEIPT(+) ref_type=RECEIPT. 남은 수량 초과 400 `RECEIPT_EXCEEDS_ORDER`, 비활성 품목도 허용 |
| `POST /api/purchase-orders/{id}/returns` `{lineId,qty,memo}` (memo 필수) | 전체 | Idempotency-Key 필수, 201 `MovementResponse`. PARTIALLY_RECEIVED·RECEIVED·CLOSED만. 원장 RETURN_OUT(−) ref_type=PURCHASE_ORDER_LINE. 누적 반품 > 입고 400 `RETURN_EXCEEDS_RECEIVED`, 상태 불변 |
| `POST /api/purchase-orders/auto-draft` | OWNER·MANAGER | 로그인 매장만 자동 발주 즉시 실행, `{purchaseOrderIds}` |

**자동 발주** (`AutoReorderService.draftFor(storeId)`, 배치와 수동 API 공용): 정책 있음 + 가용 + 이동중(오는 중인 이동) < 안전재고 + 품목·창고·공급처 활성 + 그 (품목, 창고)에 진행 중(DRAFT/ORDERED/PARTIALLY_RECEIVED) 발주 줄 없음(수동·자동 불문) → (공급처, 창고)별 DRAFT, `auto_generated=true`, `created_by=NULL`, 수량 = reorder_qty. 동시 실행은 부분 유니크 `uk_pol_auto_open (item_id, warehouse_id) WHERE auto_open`이 막는다. auto_open은 취소·마감·완납 시 false(엔티티 `moveTo`).

**배치 운영** (`global/batch/`, 매장 단위 chunk 1·실패 매장 skip은 `storeStep` 공용): `monthlyCloseJob`(매월 1일 02:00 KST) — runDate의 전월을 매장마다 `MonthlyCloseService.close`(재실행해도 기존 스냅샷 유지, 끝나지 않은 달은 IllegalArgumentException — 진행 중인 달이 저장되면 덮어쓸 수 없어서). `ledgerReconcileJob`(매일 04:00) — 매장마다 원장 합계 ≠ 잔액 on_hand인 (품목, 창고)와 로트 불일치(8단계, kind)를 ERROR 로그, 건수는 StepExecution 컨텍스트 `mismatchCount`(API·알림 없음). `autoReorderJob`(매일 03:00 KST) — 매장마다 `draftFor`, chunk 1 = 매장 단위 트랜잭션, 실패 매장은 skip(로그·writeSkipCount). `idempotencyCleanupJob`(03:30) — `created_at < now() - 24h` 삭제. 둘 다 Job 파라미터 `runDate`(LocalDate): 같은 runDate 재실행은 `JobInstanceAlreadyCompleteException`(스케줄러는 로그만). 메타 테이블 `BATCH_*`는 V3 Flyway, `spring.batch.job.enabled=false`. 스케줄러(`BatchScheduler`)는 `batch.schedule.enabled=true`일 때만(테스트는 false). 수동 재실행은 다른 runDate로 `JobLauncher` 호출, 또는 매장 단위는 `POST /api/purchase-orders/auto-draft`.

**API 요약 (3-2단계 재고 이동)** — REQUESTED → SHIPPED → RECEIVED, REQUESTED만 CANCELED. 재고를 바꾸는 POST는 `Idempotency-Key` 필수. 허용 안 된 전이 409 `INVALID_TRANSFER_STATUS`, 동시 변경 409 `TRANSFER_CONFLICT`, 다른 매장 404 `TRANSFER_NOT_FOUND`
| 경로 | 권한 | 잔액·원장 |
| --- | --- | --- |
| `POST /api/transfers` `{fromWarehouseId,toWarehouseId,memo,lines:[{itemId,qty}]}` | 전체 | 201. 출발 창고 allocated +qty(가용 부족 409 `INSUFFICIENT_STOCK`), 원장 없음. 같은 창고 400 `SAME_WAREHOUSE_TRANSFER` |
| `POST /api/transfers/{id}/ship` | 전체 | 출발 창고 on_hand·allocated −qty + 원장 TRANSFER_OUT, 도착 창고 in_transit +qty(원장 없음, 잔액 행 자동 생성) |
| `POST /api/transfers/{id}/receive` `{lines:[{lineId,receivedQty,expiresOn}],memo}` | 전체 | 모든 줄 한 번씩(최대 10,000줄). 관리 품목은 실린 날짜마다 한 줄(날짜 없으면 400 `EXPIRY_REQUIRED`, 빠짐·겹침·모르는 날짜 400 `INVALID_INPUT`). 도착 창고 on_hand +보낸·in_transit −보낸 + TRANSFER_IN, 손실(보낸 − 받은) > 0이면 on_hand −손실 + ADJUSTMENT/TRANSIT_LOSS. 초과 400 `RECEIVED_EXCEEDS_SHIPPED` |
| `POST /api/transfers/{id}/cancel` | OWNER·MANAGER | REQUESTED만. 출발 창고 allocated −qty |
| `GET /api/transfers?status=&fromWarehouseId=&toWarehouseId=` · `GET /api/transfers/{id}` | 전체 | 최신순 20건, 창고 이름·줄 수·손실 여부 / 줄(`unit`·`lotTracked`·출발 뒤 `lots[{expiresOn,qty,receivedQty,lostQty}]`)·처리자 이름 |

이동 상태 전이는 잔액보다 먼저 flush(`lockDocument`) → 같은 이동을 다른 키로 동시에 처리하면 늦은 쪽이 잔액을 건드리기 전에 409 `TRANSFER_CONFLICT`. 보존 법칙: 품목별 모든 창고 on_hand + in_transit = 처음 − 누적 손실.

**API 요약 (4-1단계 월별 수불부)** — 수량만, 월 = KST [1일 00:00, 다음 달 1일 00:00). month 형식 오류·미래 달 400 `INVALID_INPUT`, 다른 매장 창고 404
| 경로 | 권한 | 비고 |
| --- | --- | --- |
| `GET /api/reports/monthly-stock?month=yyyy-MM&warehouseId=` | OWNER·MANAGER | (품목, 창고)별 기초·입고·고객반품·이동입고·출고·공급처반품·폐기·이동출고(나가는 열 양수)·조정·기말·기말 이동중. 모두 0인 행 제외, 창고명·sku 순, 페이징 없음 |
| `GET /api/reports/monthly-stock.csv?month=&warehouseId=` | OWNER·MANAGER | 같은 내용 CSV. UTF-8 BOM, CRLF, 파일명 `수불부_yyyy-MM.csv`(RFC 5987), RFC 4180 따옴표, 텍스트 칸이 `= + - @`로 시작하면 `'` 접두(수식 주입 방지) |

기초 = 전월 `monthly_stock_snapshot`이 매장에 있으면 스냅샷(없는 품목은 0), 없으면 원장 합계. 그달 열은 유형별 순합계(정정 행 상계). 기말 이동중은 이동 문서로 계산(`shipped_at < 월말 ≤ received_at`).

**API 요약 (6단계 재고 실사)** — OPEN → COMPLETED 또는 CANCELED. 창고마다 OPEN 1개(부분 유니크 `uk_stock_count_open`). 허용 안 된 전이 409 `INVALID_COUNT_STATUS`, 다른 매장 404 `STOCK_COUNT_NOT_FOUND`
| 경로 | 권한 | 비고 |
| --- | --- | --- |
| `POST /api/stock-counts` `{warehouseId,memo}` | 전체 | 201. 진행 중이면 409 `COUNT_ALREADY_OPEN` |
| `GET /api/stock-counts?warehouseId=&status=` · `GET /api/stock-counts/{id}` | 전체 | 최신순 20건, 센 품목 수·차이 품목 수(날짜 여러 줄도 한 품목) / 줄: 센 수량·book·차이·처리자·`lotTracked`·`expiresOn` |
| `PUT /api/stock-counts/{id}/lines/{itemId}` `{countedQty,expiresOn}` · `DELETE` 같은 경로`?expiresOn=` | 전체 | 관리 품목은 날짜마다 한 줄(필수 400 `EXPIRY_REQUIRED`, 비관리는 금지 400), book = 그 로트 수량. 화면은 칸을 비우면 DELETE. 입력 순간의 on_hand를 `book_qty`로 저장, 같은 품목은 덮어쓰기. 키 없음(덮어쓰기라 멱등) |
| `POST /api/stock-counts/{id}/complete` | OWNER·MANAGER | Idempotency-Key 필수. 차이(센 − book) ≠ 0인 줄만 on_hand ± 차이 + 원장 ADJUSTMENT/COUNT, ref_type=STOCK_COUNT(정정 불가). 한 품목 안에서는 늘리는 줄 먼저(합계가 같은 날짜 교정이 할당에 막히지 않게). 가용·로트 부족 시 전부 롤백 409. 센 뒤 관리 설정이 바뀐 줄에 차이가 있으면 409 `COUNT_LINE_OUTDATED`(품목 이름 포함) |
| `POST /api/stock-counts/{id}/cancel` | OWNER·MANAGER | OPEN만 |

실사 잠금: 줄 입력은 실사 행 `FOR SHARE`(여러 명이 동시에 세도 됨), 확정·취소는 `FOR UPDATE` 후 줄을 읽는다 → 확정 중 들어온 입력은 기다렸다가 409.

**API 요약 (6단계 품목 CSV 일괄 등록)** — OWNER·MANAGER, multipart `file` + `warehouseId`(초기재고 칸이 하나라도 있으면 필수, 없으면 400)
| 경로 | 비고 |
| --- | --- |
| `POST /api/items/import/preview` | 저장 없음. `{newCount,existsCount,errorCount,rows:[{line,sku,…,opening,status NEW·EXISTS·ERROR,errors[]}]}` |
| `POST /api/items/import` | Idempotency-Key 필수(이미 있는 SKU 줄의 초기재고는 무시, 창고도 요구하지 않음)(지문 = 파일 SHA-256 + warehouseId), 201. 다시 검증해 ERROR가 있으면 400 `{code:IMPORT_INVALID,message,preview}`로 아무것도 안 만듦. NEW만 품목 생성 + 초기재고 > 0이면 ADJUSTMENT/OPENING 원장(메모 "CSV 일괄 등록"). 그사이 생긴 SKU는 EXISTS로 건너뜀 |

파서 `ItemCsvParser`: 머리글 이름으로 열 찾기(SKU·이름/name·단위/unit 필수, 분류·바코드·초기재고·유통기한 선택. 유통기한이 있으면 관리 품목으로 만들고 초기재고를 그 로트로, `2027-01-10`·`.`·`/` 구분, 초기재고 없이 날짜만 있으면 오류), UTF-8 엄격 → 실패 시 MS949, BOM 제거, RFC 4180, 빈 줄 건너뜀, 최대 1000줄. `BusinessException(code, message)`로 사유를 구체적으로 줄 수 있다.

**묶음(B1)**: `item.pack_name·pack_size`(V10, 둘 다 있거나 둘 다 NULL)를 발주 줄 저장 때 `purchase_order_line`에 복사하고 확정 뒤에는 바꾸지 않는다. **수량은 DB·API 모두 낱개**, 묶음 줄의 `unitPrice`만 묶음 하나의 가격(낱개로 나누면 금액이 틀어져서). 권장·자동 발주는 `Pack.ceil`로 묶음 배수로 올림(정책 값은 그대로). 응답 `packName·packSize`: 품목·`StockRow`·실사 줄·권장은 품목의 현재 값, 발주 줄은 복사된 값. 출고·폐기·반품·이동·초기재고는 낱개만.

**권장 발주 수량** `GET /api/purchase-orders/suggestions?warehouseId=&supplierId=&itemIds=1,2` (OWNER·MANAGER, 제안만 — 자동 발주는 정책 reorder_qty 사용): 하루 사용량 = 최근 28일 (ISSUE + DISPOSAL + TRANSFER_OUT) 순합계(정정 상계) ÷ 기간(첫 원장부터 오늘까지 일수를 7~28로 자름, KST). 권장 = 올림(하루 × (리드타임 + 7) + 안전재고 − (가용 + 이동중 + ORDERED·PARTIALLY_RECEIVED 남은 수량)), 0 미만 0, 사용 0이면 null("사용 기록 부족"). 리드타임은 supplierId → 정책 공급처 → 0. 응답은 요청 품목 순서, 근거 값 전부 포함. 테스트는 원장 시각을 못 바꾸므로 `now`를 미래로 넘겨 검증

**API 요약 (8단계 로트·유통기한)** — 품목 `lotTracked`(생성·수정, 바꿀 때 그 품목 잔액 행이 모두 실재고·할당·이동중 0이어야, 아니면 409 `LOT_TRACKING_LOCKED`)
| 경로·필드 | 규칙 |
| --- | --- |
| 들어오는 업무 `expiresOn`: 초기재고, 고객 반품(단건·일괄 줄마다), 입고 줄(`{lineId,qty,expiresOn}`, 날짜가 여럿이면 같은 lineId를 날짜마다 한 줄) | 관리 품목은 필수 400 `EXPIRY_REQUIRED`, 비관리 품목에 보내면 400 `INVALID_INPUT` |
| 폐기 `lotId`(단건·일괄 줄마다) | 없으면 유통기한 빠른 순(지난 로트 포함). 다른 품목·창고 로트 404 `LOT_NOT_FOUND`, 모자라면 409 `INSUFFICIENT_STOCK`. 일괄은 로트가 다르면 같은 품목 두 줄 허용 |
| 출고 | 오늘(KST) 이전 로트 제외, 빠른 순으로 나눠 뺌(원장도 로트마다 한 행). 지난 로트까지 합하면 충분하면 409 `EXPIRED_STOCK_ONLY`. 이동 요청이 잡아 둔 할당만큼은 지나지 않은 로트에 남겨야 함(폐기·공급처 반품·실사는 이 검사 없음). `lotId`를 보내면 400 |
| 공급처 반품 · 정정 | 공급처 반품은 빠른 순(지난 것 포함). 정정은 원래 행의 로트로 되돌림 |
| 이동(2단계) | 요청은 할당만(지나지 않은 로트 합계 < 할당이면 409), 출발이 지나지 않은 로트를 빠른 순으로 빼 `transfer_line_lot`에 날짜별 저장, 도착·손실은 그 날짜 로트로. 이동 중에는 로트 행이 없고 `in_transit`만. 요청 뒤 날짜가 지나면 출발 409 `EXPIRED_STOCK_ONLY` → 취소 후 폐기. 이동 중에 지난 것은 도착 허용 |
| 실사(2단계) | 날짜별 줄(위 실사 표). 안 센 날짜는 그대로 |
| `GET /api/lots?warehouseId=&itemIds=1,2` | 여러 품목(1~100)의 남은 로트 `[{itemId,lotId,expiresOn,onHand,status}]`(실사·이동 화면) |
| `GET /api/stocks/{itemId}/lots?warehouseId=` | 남은 로트(on_hand > 0) `[{lotId,expiresOn,onHand,status}]`, status `EXPIRED`·`SOON`(오늘~3일 뒤)·`OK` |
| `GET /api/lots/expiring?warehouseId=`(선택) | 지남+임박, 활성 품목·창고, 유통기한·품목명 순 최대 50 |
| 응답 필드 | `MovementResponse.lots[{lotId,expiresOn,qty}]`(qty = 원장 행 합), `StockRow.lotTracked·nextExpiresOn·expiredQty`, `LedgerRow.expiresOn`, 발주서 줄 `lotTracked` |

로트 처리는 `StockService.applyOne`에서 잔액 전략 다음에 `LotAllocator`(JdbcTemplate, 로트 행을 (expires_on, id) 순으로 `FOR UPDATE`)가 한다. 모든 변경이 `lot_tracked`를 품목 행 `FOR SHARE`로 읽고(표시 전환은 품목 행 `FOR UPDATE` 후 잔액 확인 → 동시 변경과 직렬화, 잔액 행은 잠그지 않아 교착 없음). 나가는 변경도 `StockChange.expiresOn`으로 그 날짜 로트를 지정할 수 있다(이동 손실·실사 전용, 출고는 금지). 원장은 로트마다 한 행(`stock_ledger.lot_id`). 일괄 업무의 `EXPIRED_STOCK_ONLY`도 품목 이름을 붙인다. 불변식: 관리 품목은 로트 on_hand 합 = 잔액 on_hand, 로트마다 원장(lot_id) 합 = 로트 on_hand → `ledgerReconcileJob`이 `LedgerMismatch.kind`(`BALANCE`·`LOT_SUM`·`LOT_LEDGER`)로 함께 검사. 테이블 `stock_lot`(V8, 유니크 `(item_id, warehouse_id, expires_on)`, `CHECK on_hand >= 0`).

**문서 기반 원장**: `StockChange`·원장의 `ref_type/ref_id`가 있는 행(입고·공급처 반품·이동)은 `/api/ledger/{id}/reverse` 불가 409 `REVERSE_NOT_ALLOWED` — 문서 수량과 원장이 어긋나지 않게. 입고·반품은 `PurchaseOrderService.getForChange`(`OPTIMISTIC_FORCE_INCREMENT`)로 읽어 줄 수량만 바뀌어도 발주서 version이 오른다(동시 부분 입고의 수량 유실 방지).

안전재고 정책을 저장하면 `ensureBalance`로 0 잔액 행이 생긴다 → 재고 기록이 없는 정책 품목도 현재고·미달 목록에 나온다.

**패턴**: 도메인 서비스의 `get(storeId, id)`가 매장 소속 검증 + NOT_FOUND를 담당 → 다른 도메인은 이걸 재사용(예: `StockPolicyService`). Querydsl은 `XxxRepositoryCustom` + `XxxRepositoryImpl`. 수정 요청 DTO는 null=변경 없음.

**재고 변경 경로 (2단계, 3-2에서 세 수량으로 확장)** — 수량을 바꾸는 코드는 이 경로 하나뿐이다:
`StockCommandExecutor.execute`(트랜잭션 + 낙관적 충돌 시 최대 10회 재시도) → `StockService.apply(StockChange)` / `applyAll(List)`(`propagation=MANDATORY`: 변경마다 `ensureBalance` → `StockLockStrategy.apply` → 원장 INSERT).
`StockChange`는 `BalanceDelta(onHand, allocated, inTransit)`를 담는다. 전략은 세 컬럼을 한 UPDATE로 더하고 결과 가용(실재고 − 할당) < 0이면 `INSUFFICIENT_STOCK`. **원장은 실재고가 바뀔 때만**(type 없음 ⇔ 실재고 증감 0) → 원장 합계 = 실재고. `applyAll`은 (item_id, warehouse_id) 순으로 안정 정렬해 적용(여러 행을 잠그는 업무의 교착 방지), 결과는 입력 순서.
`stock_balance`를 바꾸는 SQL은 `domain/stock/strategy/`의 세 구현(PESSIMISTIC / CONDITIONAL / OPTIMISTIC)과 `ensureBalance`에만 있다. 전략은 `stock.lock-strategy` 설정으로 고른다. `StockBalance`·`StockLedger` 엔티티는 `@Immutable`(조회 전용).
멱등성: `IdempotencyService.run(storeId, key, fingerprint, type, action)`을 같은 트랜잭션 안에서 호출 — 키를 `ON CONFLICT DO NOTHING`으로 먼저 넣고, 이미 있으면 저장된 응답 반환(본문 다르면 422). 업무 실패 시 키도 롤백. 24시간 지난 키는 `idempotencyCleanupJob`이 매일 지운다.

**설정·비밀값**: `jwt.secret`은 `application.yml`에 기본값이 없다(`${JWT_SECRET}`) → 운영에서 환경변수가 없으면 기동 실패. `bootRun`은 자동으로 `local` 프로파일(`application-local.yml`의 개발용 키), 테스트는 `application-test.yml`.

**인증 (5단계에서 바꿈)**: `JwtAuthenticationFilter`가 토큰 검증 후 회원을 PK로 다시 읽는다. 비활성이면 401, 역할·매장은 DB 값 → 비활성화·강등이 다음 요청부터 적용. 토큰 수명 `P7D`.

**화면 규칙**: 입고·실사 수량은 `PackQtyInput`(밖으로는 낱개 합계 글자, 두 칸을 모두 벗어나야 onBlur, 묶음 칸 Enter는 낱개 칸으로). 묶음 계산은 `format.ts`의 `splitPack`·`joinPack`·`packsFor`(1000배 정수)로만 하고 직접 나누지 않는다. 실사 저장·확정은 `CountPages`의 `inOrder`로 한 번에 하나씩(늦은 응답이 방금 저장한 칸을 비우지 않게), 저장 못 한 칸이 있으면 확정을 막는다. 품목 검색칸은 `SearchBox`(Enter·스캔 결과가 정확히 1건이면 바로 고름). 재고를 바꾸는 POST는 `useKeyedPost`로만 보낸다(같은 내용 재시도 = 같은 Idempotency-Key, 성공하면 버림, 키는 `crypto.getRandomValues` — HTTP 주소에서 `randomUUID`가 없어서). 브라우저 `confirm` 대신 `ConfirmSheet`. 출고·폐기·반품은 담기 목록(`lib/cart.ts`) + 일괄 API만 쓴다(목록이 비었을 때만 검색이 펼쳐지고, 그 뒤엔 "+ 품목 더 담기" 시트). 앱 아이콘은 `node checks/make-icons.mjs`로 다시 만든다. `tsconfig`의 `allowImportingTsExtensions`는 `npm run check`(node)가 lib 파일끼리 `.ts` 확장자로 가져오게 하려는 것. 상태 색은 항상 글자와 함께(`Badge`). 역할별 화면은 `App.tsx`의 `Manager`·`Owner`로 감싼다.

**알려진 한계 (1단계에서 받아들임)**
- 비밀번호는 8~64자이면서 UTF-8 72바이트 이하(BCrypt 한계, 한글 24자).

**환경 메모**: 이 PC의 `python`은 Windows 스토어 스텁이라 동작하지 않는다. 파일 수정은 Edit 도구로.
