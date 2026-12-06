# 소상공인용 발주·재고 관리 미니 ERP 기획서

작성일: 2026-12-06

## 1. 프로젝트 개요

소상공인이 엑셀이나 수기로 하던 발주·재고 관리를 웹으로 옮기는 미니 ERP다(가칭 **재고노트**). 핵심은 재고를 숫자 하나로 덮어쓰지 않고, 모든 변동을 원장에 한 줄씩 쌓아서 "왜 이 수량인지"를 언제든 설명할 수 있게 만드는 것이다.

**대상 사용자**

- 매장 1~3곳과 작은 창고를 함께 운영하는 사장(카페, 소형 도소매점 등)
- 역할은 사장(OWNER), 매니저(MANAGER), 직원(STAFF) 세 가지로 나눈다

**포트폴리오에서 보여줄 백엔드 역량**

- 재고 원장 기반 데이터 모델링: 이력과 현재고를 분리해서 설계
- 동시성 제어: 같은 품목에 출고가 동시에 들어와도 재고가 음수가 되지 않게 처리
- 배치·스케줄러: 안전재고 미달 품목을 찾아 발주서를 자동 생성
- 조회 성능: Querydsl 동적 검색, 인덱스 설계, 기간별 수불부 집계
- 배포와 운영: Docker, CI/CD, 테스트 코드, API 문서화

결제·회계·세금계산서는 범위에 넣지 않고 재고와 발주에 집중한다.

## 2. 핵심 개념: 재고 원장

재고는 원장(stock_ledger)에 쌓인 변동의 합이다. 원장 행은 추가만 하고 수정·삭제하지 않으며, 잘못 기록한 건은 반대 부호의 정정 행으로 바로잡는다.

- **원장(stock_ledger)**: 품목 × 창고 단위로 `+/-` 수량, 변동 유형, 근거 문서(발주·이동·실사 번호), 발생 시각, 처리자를 기록한다.
- **잔액(stock_balance)**: 매번 원장을 SUM하면 느리므로 품목 × 창고별 현재고를 따로 둔다. 원장 기록과 잔액 갱신은 반드시 같은 트랜잭션에서 처리한다.
- **정합성 검증**: 야간 배치가 원장 합계와 잔액을 비교해서 어긋난 품목을 리포트한다.
- **수량 구분**: 실재고(on_hand), 할당(allocated, 출고 예정으로 잡아둔 수량), 가용(= 실재고 − 할당), 이동중(in_transit)을 나눠서 관리한다.

| 변동 유형 | 부호 | 발생 시점 | 예시 |
| --- | --- | --- | --- |
| RECEIPT (입고) | + | 발주 물품 입고 확정 | 원두 10kg 입고 |
| ISSUE (출고) | − | 판매·사용 | 매장 사용 2kg |
| RETURN_IN (고객 반품) | + | 반품 물품 재입고 | 미개봉 상품 반품 |
| RETURN_OUT (공급처 반품) | − | 불량품 공급처로 반송 | 파손 박스 반품 |
| DISPOSAL (폐기) | − | 유통기한 경과·파손 | 우유 3팩 폐기 |
| TRANSFER_OUT (이동 출발) | − | 출발 창고에서 반출 | 창고 → 1호점 |
| TRANSFER_IN (이동 도착) | + | 도착 창고에서 수령 | 1호점 수령 |
| ADJUSTMENT (실사 조정) | ± | 실사 수량과 장부 차이 | 장부 12, 실물 11 → −1 |

## 3. 기능 명세

MVP는 기준정보, 입고·출고·반품·폐기, 발주와 자동 발주, 재고 이동, 현재고·원장 조회까지다. 확장 기능은 MVP를 배포한 뒤 하나씩 붙인다.

| 모듈 | MVP | 확장 |
| --- | --- | --- |
| 매장·사용자 | 매장(테넌트) 생성, 역할별 권한(OWNER/MANAGER/STAFF), JWT 로그인 | 직원 초대 링크, 매장별 활동 로그 |
| 기준정보 | 품목(SKU, 단위, 카테고리), 공급처(리드타임), 창고, 품목·창고별 안전재고와 기본 발주 수량 | 바코드, 단위 환산(1박스 = 24개), 엑셀 일괄 등록 |
| 입고 | 발주서 기준 입고 확정, 부분 입고 | 검수(불량 수량 분리), 로트·유통기한 관리 |
| 출고 | 수동 출고 등록(판매·사용), 가용 재고 부족 시 거부 | 엑셀 일괄 출고, 외부 POS 연동용 출고 API |
| 반품·폐기 | 고객 반품, 공급처 반품, 사유 코드가 있는 폐기 | 일정 수량 이상 폐기 시 사장 승인 |
| 발주 | 발주서 작성·상태 관리, 안전재고 미달 시 자동 발주서 초안 생성 | 리드타임과 최근 사용량 기반 권장 수량 계산, 발주서 PDF 출력 |
| 재고 이동 | 이동 요청 → 출발 → 도착, 이동중 수량 표시 | 도착 수량 차이(분실·파손) 처리 |
| 재고 실사 | — | 실사 등록 → 차이 확인 → 조정 기록 |
| 조회·리포트 | 현재고 목록, 품목별 원장 이력, 기간별 수불부(기초·입고·출고·기말) | 재고 회전율, 대시보드, 특정 날짜 기준 재고 |
| 알림 | 안전재고 미달 화면 알림 | 이메일·카카오 알림톡 |

## 4. 업무 흐름

시스템의 중심은 "재고가 줄면 발주가 나가고, 입고되면 다시 채워지는" 순환이다. 자동 발주는 초안까지만 만들고, 실제 주문은 사장이 확인한 뒤 확정한다.

```mermaid
flowchart LR
    A[출고·폐기<br/>재고 감소] --> B[안전재고 미달 감지<br/>매일 새벽 배치]
    B --> C[발주서 초안 생성<br/>상태 DRAFT]
    C --> D[사장 확인·확정<br/>상태 ORDERED]
    D -- 공급처 배송 --> E[입고 확정<br/>부분 입고 가능]
    E --> F[원장 기록<br/>RECEIPT + 잔액 증가]
    F -- 재고 회복 --> A
```

**주요 시나리오**

1. 입고: 발주서(ORDERED)에 대해 도착 수량을 입력해 입고 확정 → 원장 RECEIPT, 잔액 증가. 일부만 오면 PARTIALLY_RECEIVED로 두고 나머지를 기다린다.
2. 출고: 품목·창고·수량을 입력 → 가용 재고보다 많으면 거부, 아니면 원장 ISSUE와 잔액 감소.
3. 반품: 고객 반품은 RETURN_IN(+), 공급처 반품은 RETURN_OUT(−)으로 기록하고 원래 발주서와 연결한다.
4. 폐기: 사유 코드(유통기한, 파손, 기타)와 함께 DISPOSAL(−) 기록.
5. 재고 이동: 요청(REQUESTED) → 출발(SHIPPED, 출발 창고 TRANSFER_OUT, 이동중 증가) → 도착(RECEIVED, 도착 창고 TRANSFER_IN, 이동중 감소).
6. 자동 발주: 배치가 `가용 재고 < 안전재고`인 품목을 찾아 공급처별로 묶은 발주서 초안(DRAFT)을 만들고, 이미 진행 중인 발주가 있는 품목은 건너뛴다.

**발주서 상태 전이**

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> ORDERED
    ORDERED --> PARTIALLY_RECEIVED
    PARTIALLY_RECEIVED --> RECEIVED
    ORDERED --> RECEIVED
    DRAFT --> CANCELED
    ORDERED --> CANCELED
```

취소(CANCELED)는 입고 전(DRAFT, ORDERED)에서만 가능하다.

## 5. 데이터 모델

모든 테이블은 `store_id`로 매장을 구분하고, 재고 수량은 `stock_ledger`(이력)와 `stock_balance`(현재값) 두 곳에만 존재한다.

| 엔티티 | 주요 컬럼 | 비고 |
| --- | --- | --- |
| store | id, name | 테넌트 단위 |
| member | id, store_id, email, role | 역할: OWNER / MANAGER / STAFF |
| warehouse | id, store_id, name, type | type: STORE(매장) / WAREHOUSE(창고) |
| item | id, store_id, sku, name, unit, category, active | (store_id, sku) 유니크 |
| supplier | id, store_id, name, lead_time_days, contact | |
| stock_policy | item_id, warehouse_id, safety_stock, reorder_qty, supplier_id | 품목 × 창고별 안전재고·기본 발주량 |
| stock_ledger | id, item_id, warehouse_id, type, qty(±), ref_type, ref_id, occurred_at, created_by, memo | 추가만 허용. 인덱스 (item_id, warehouse_id, occurred_at) |
| stock_balance | item_id, warehouse_id, on_hand, allocated, in_transit, version | PK (item_id, warehouse_id) |
| purchase_order | id, store_id, supplier_id, warehouse_id, status, auto_generated, ordered_at, expected_at | status: DRAFT / ORDERED / PARTIALLY_RECEIVED / RECEIVED / CANCELED |
| purchase_order_line | id, po_id, item_id, ordered_qty, received_qty, unit_price | |
| receipt, receipt_line | id, po_id, received_at / item_id, qty | 입고 1건 = 원장 RECEIPT 여러 행 |
| transfer, transfer_line | id, from_wh, to_wh, status / item_id, qty, received_qty | status: REQUESTED / SHIPPED / RECEIVED / CANCELED |
| daily_stock_snapshot | date, item_id, warehouse_id, on_hand | 일 마감 스냅샷, 기간 조회 성능용 |

원장의 `ref_type`, `ref_id`로 각 변동이 어떤 발주·입고·이동·실사 문서에서 나왔는지 거슬러 올라갈 수 있다.

## 6. API 설계

재고 수량을 직접 수정하는 API는 만들지 않는다. 수량은 입고·출고·폐기·이동·실사 같은 업무 API를 거쳐서만 바뀌고, 그때마다 원장에 기록된다.

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| POST | /api/auth/login | 로그인, JWT 발급 |
| GET / POST / PATCH | /api/items | 품목 조회(검색·페이징), 등록, 수정 |
| PUT | /api/items/{id}/policies/{warehouseId} | 품목·창고별 안전재고와 기본 발주량 설정 |
| GET / POST | /api/suppliers, /api/warehouses | 공급처·창고 관리 |
| GET | /api/stocks?warehouseId=&belowSafety= | 현재고 목록, 안전재고 미달만 보기 |
| GET | /api/stocks/{itemId}/ledger?from=&to= | 품목 원장 이력 |
| GET | /api/reports/stock-movement?from=&to= | 기간별 수불부(기초·입고·출고·기말) |
| POST | /api/issues | 출고 등록 (판매·사용) |
| POST | /api/returns | 고객 반품 / 공급처 반품 |
| POST | /api/disposals | 폐기 등록 (사유 코드) |
| GET / POST | /api/purchase-orders | 발주서 목록, 작성 |
| POST | /api/purchase-orders/{id}/confirm | DRAFT → ORDERED |
| POST | /api/purchase-orders/{id}/receipts | 입고 확정 (부분 입고 가능) |
| POST | /api/purchase-orders/{id}/cancel | 발주 취소 |
| POST | /api/transfers | 재고 이동 요청 |
| POST | /api/transfers/{id}/ship, /receive | 이동 출발, 도착 확정 |
| POST | /api/stock-counts | 실사 등록 후 차이 조정 (확장) |

상태를 바꾸는 POST 요청에는 `Idempotency-Key` 헤더를 받아서, 같은 요청이 두 번 들어와도 입고·출고가 한 번만 처리되게 한다.

## 7. 기술 스택과 아키텍처

백엔드는 Java/Spring Boot, Spring Data JPA, Querydsl로 구성하고, 프론트는 펫케어 프로젝트에서 쓴 React를 그대로 쓴다. 백엔드와 프론트는 모노레포 하나로 관리한다.

| 영역 | 기술 | 쓰임 |
| --- | --- | --- |
| 언어·프레임워크 | Java 21, Spring Boot 3 | API 서버 |
| 데이터 접근 | Spring Data JPA, Querydsl | CRUD, 동적 검색, 집계 조회 |
| DB | PostgreSQL, Flyway | 부분 유니크 인덱스, 스키마 버전 관리 |
| 배치 | Spring Batch 또는 @Scheduled | 자동 발주, 일 마감 스냅샷, 정합성 검증 |
| 인증 | Spring Security, JWT | 로그인, 역할별 권한 |
| 테스트 | JUnit 5, Testcontainers, k6 | 단위·통합 테스트, 동시성·부하 테스트 |
| 문서화 | springdoc(Swagger) | API 명세 |
| 배포 | Docker, GitHub Actions, AWS EC2·RDS, Nginx | CI/CD, 운영 환경 |
| 프론트 | React | 웹·모바일 반응형 화면 |

```mermaid
flowchart LR
    Client[React 웹<br/>반응형 SPA]
    subgraph EC2[AWS EC2 · Docker Compose]
        Nginx[Nginx<br/>정적 파일 · 프록시]
        API[Spring Boot<br/>업무 API + 배치]
    end
    DB[(PostgreSQL<br/>RDS · Flyway)]
    CI[GitHub Actions<br/>빌드 · 테스트]
    Img[Docker 이미지<br/>레지스트리 업로드]

    Client --> Nginx --> API --> DB
    CI --> Img -- 배포 --> EC2
```

부하 테스트에서 DB 락만으로 한계가 보이면 그때 Redis 분산락이나 캐시를 추가한다.

## 8. 기술적 도전 과제와 해결 방향

면접에서 설명할 거리는 이 표에서 나온다. 과제마다 해결 방법을 두 가지 이상 비교하고, 검증 결과를 수치로 남겨서 블로그와 README에 정리한다.

| 과제 | 해결 방향 | 검증 방법 |
| --- | --- | --- |
| 동시 출고로 재고가 음수가 됨 | ① `stock_balance` 행 비관적 락(SELECT FOR UPDATE) ② 조건부 UPDATE(`on_hand - :qty >= 0`일 때만 차감) ③ 낙관적 락(version) + 재시도. 세 방식을 비교한 뒤 하나를 선택 | 100개 스레드 동시 출고 테스트로 최종 재고와 실패 건수 확인, 방식별 처리 시간 비교 |
| 원장과 잔액이 어긋남 | 원장 INSERT와 잔액 UPDATE를 한 트랜잭션에서 처리, 재고 변경은 하나의 서비스 메서드로만 통과 | 야간 정합성 검증 배치(원장 SUM vs 잔액), 불일치 0건 확인 |
| 자동 발주서가 중복 생성됨 | 품목·창고별로 미완료 발주가 있으면 건너뜀, PostgreSQL 부분 유니크 인덱스로 DB에서도 막음 | 배치를 연속 두 번 실행해도 발주서가 한 번만 생기는지 테스트 |
| 입고 확정 버튼 중복 클릭 | 상태 전이 검사(이미 RECEIVED면 거부) + 발주서 낙관적 락 + Idempotency-Key | 같은 요청 동시 전송 테스트, 원장 RECEIPT 행 수 확인 |
| 재고 이동 중 수량 누락 | 출발 시 TRANSFER_OUT과 in_transit 증가, 도착 시 TRANSFER_IN과 in_transit 감소, 수량 차이는 ADJUSTMENT로 기록 | 이동 전후 전체 창고 합계 + 이동중 수량이 같은지 확인 |
| 기간 수불부·원장 조회가 느림 | 복합 인덱스, Querydsl 프로젝션으로 필요한 컬럼만 조회, `daily_stock_snapshot`으로 기초재고 계산 | 원장 더미 수십만 건 기준 실행 계획(EXPLAIN)과 응답 시간 개선 전후 비교 |
| 다른 매장 데이터가 보임 | 인증 정보의 store_id를 모든 조회 조건에 적용, 리소스 소유 검증 | 다른 매장 ID로 요청 시 403/404 나오는 통합 테스트 |

## 9. 개발 일정과 마일스톤

혼자 진행하는 기준으로 8주 안에 MVP 배포까지 마치고, 확장 기능(실사, 로트·유통기한, 알림)은 그 뒤에 붙인다. 기간은 제안이므로 실제 가용 시간에 맞춰 조정한다.

| 기간 | 단계 | 작업 |
| --- | --- | --- |
| 1~2주 | 설계·기반 | 요구사항·ERD 확정, 프로젝트·인증 세팅, 기준정보 CRUD |
| 3~4주 | 재고 코어 | 원장·잔액 구조, 입고·출고·반품·폐기, 동시 출고 테스트 |
| 5~6주 | 발주·이동 | 발주서 상태 관리, 자동 발주 배치, 창고 간 재고 이동 |
| 7~8주 | 조회·배포 | 수불부·성능 개선, CI/CD 배포, README·회고 글 |

각 단계가 끝날 때마다 도전 과제 표의 검증 결과를 기술 블로그 글 한 편으로 정리하면, 8주 뒤 README와 면접 자료가 함께 쌓인다.
