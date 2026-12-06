# 1단계 기반 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 매장(테넌트) 가입·JWT 로그인·직원 관리·기준정보(창고·공급처·품목·안전재고 정책) API를 PostgreSQL 위에 만들고, 매장 격리와 역할 권한을 통합 테스트로 증명한다.

**Architecture:** `backend/` 단일 Spring Boot 앱, 도메인별 패키지. storeId는 JWT → `LoginMember` → 서비스 → `findByIdAndStoreId`로만 흐른다. 스키마는 Flyway, JPA는 validate.

**Tech Stack:** Java 21, Spring Boot 3.5.16, Gradle(Groovy, wrapper), Spring Data JPA, Querydsl 5.1.0(jakarta), Spring Security, jjwt 0.12.6, springdoc 2.8.17, Flyway, PostgreSQL 17, Testcontainers 1.21.4, Lombok.

**Spec:** `docs/superpowers/specs/2026-12-06-foundation-design.md`

## Global Constraints

- 모든 명령은 `backend/`에서 실행(`./gradlew ...`). Windows Git Bash 기준.
- storeId는 요청 본문·파라미터로 받지 않는다. 오직 `LoginMember.storeId()`.
- 서비스에서 `findById` 금지, 항상 `findByIdAndStoreId(id, storeId)`. 다른 매장 리소스 → 404.
- 권한 부족 → 403, 인증 없음 → 401.
- 수량: DB `NUMERIC(12,3)`, Java `BigDecimal`.
- 삭제 API 없음. 비활성화는 `active=false`.
- 에러 응답 JSON: `{"code": "<ERROR_CODE>", "message": "<한국어 메시지>"}`. 검증 실패는 `code=INVALID_INPUT`, `message`에 필드별 메시지.
- JWT 만료 2시간, 비밀키 환경변수 `JWT_SECRET`(기본값은 local/test 프로파일에서만).
- 테스트는 Testcontainers PostgreSQL(`postgres:17-alpine`)로만. H2 금지.
- 응답 DTO는 record, 엔티티 노출 금지.
- 각 태스크 커밋에 CLAUDE.md "진행 상황"/구조 갱신 포함. 커밋 메시지 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. 이메일 대소문자·공백 차이(`Owner@A.com ` vs `owner@a.com`)로 중복 가입·로그인 실패 → 저장·조회 전에 trim + 소문자화. (Task 2 테스트)
2. 같은 매장에서 SKU·창고명·공급처명 중복 등록 → 500이 아니라 409 `DUPLICATE_*`. 다른 매장끼리는 같은 SKU 허용. (Task 4, 5 테스트)
3. 정책 설정 시 다른 매장의 창고/공급처 ID를 끼워 넣기 → 404. (Task 6 테스트)
4. 비활성 직원 로그인 → 계정 존재를 드러내지 않도록 비밀번호 오류와 똑같이 401 `INVALID_CREDENTIALS`. (Task 3 테스트)
5. 수량 소수 4자리 이상·음수(`safety_stock=-1`, `reorder_qty=0`, `1.2345`) → 400. (Task 6 테스트)

---

## File Structure

```
docker-compose.yml                       # postgres:17-alpine, db stockledger
backend/
  build.gradle, settings.gradle, gradlew*
  src/main/resources/application.yml     # local 프로파일 기본, JWT_SECRET, ddl-auto=validate
  src/main/resources/db/migration/V1__init.sql
  src/main/java/com/stockledger/
    StockLedgerApplication.java
    global/common/BaseTimeEntity.java
    global/config/{QuerydslConfig,OpenApiConfig}.java
    global/exception/{ErrorCode,BusinessException,ErrorResponse,GlobalExceptionHandler}.java
    global/security/{SecurityConfig,JwtProvider,JwtAuthenticationFilter,LoginMember}.java
    domain/store/{Store,StoreRepository}.java
    domain/member/{Member,Role,MemberRepository,MemberService,MemberController}.java, dto/
    domain/auth/{AuthService,AuthController}.java, dto/
    domain/warehouse/{Warehouse,WarehouseType,WarehouseRepository,WarehouseService,WarehouseController}.java, dto/
    domain/supplier/{Supplier,SupplierRepository,SupplierService,SupplierController}.java, dto/
    domain/item/{Item,ItemRepository,ItemRepositoryCustom,ItemRepositoryImpl,ItemService,ItemController}.java, dto/
    domain/item/policy/{StockPolicy,StockPolicyId,StockPolicyRepository,StockPolicyService}.java, dto/
  src/test/java/com/stockledger/
    support/{IntegrationTest,TestFixtures}.java
    ...도메인별 *IntegrationTest, 엔티티 단위 테스트
```

---

### Task 1: 프로젝트 골격 + DB + 테스트 인프라

**Files:**
- Create: `docker-compose.yml`, `backend/build.gradle`, `backend/settings.gradle`, gradle wrapper, `application.yml`, `V1__init.sql`, `StockLedgerApplication.java`, `QuerydslConfig.java`, `BaseTimeEntity.java`, `support/IntegrationTest.java`
- Test: `backend/src/test/java/com/stockledger/ApplicationContextTest.java`

**Interfaces:**
- Produces: `@IntegrationTest` 메타 애너테이션(`@SpringBootTest` + `@AutoConfigureMockMvc` + `@ActiveProfiles("test")` + 싱글턴 PostgreSQL 컨테이너 `@ServiceConnection`). 테스트 간 격리는 `@Transactional` 대신 각 테스트가 고유 이메일·매장을 새로 만드는 방식(`TestFixtures`, Task 2).
- Produces: `JPAQueryFactory` 빈.
- Produces: `BaseTimeEntity`(`createdAt`, `updatedAt`, JPA Auditing).

- [ ] **Step 1:** `git init` 완료 상태. `gradle wrapper --gradle-version 9.4.0`(또는 설치된 gradle로 생성)으로 `backend/`에 wrapper 생성, `settings.gradle`에 `rootProject.name = 'stockledger'`.
- [ ] **Step 2:** `build.gradle` 작성 — petcare(`E:\projects\petcare-project\backend\build.gradle`) 구성을 따르되: Boot `3.5.16`, `group='com.stockledger'`, MySQL·Redis·WebSocket·dotenv 제거, `runtimeOnly 'org.postgresql:postgresql'`, `implementation 'org.flywaydb:flyway-core'`, `'org.flywaydb:flyway-database-postgresql'`, springdoc `2.8.17`, `testImplementation 'org.testcontainers:postgresql'`, `set('testcontainers.version','1.21.4')`, H2 없음. Querydsl 생성 디렉터리 설정은 petcare 그대로.
- [ ] **Step 3:** `docker-compose.yml`(루트): `postgres:17-alpine`, DB/유저/비번 `stockledger`, 포트 `5432:5432`, 볼륨 `pg_data`, `TZ: Asia/Seoul`.
- [ ] **Step 4:** `V1__init.sql` — 스펙 7절 6개 테이블 전부. 제약: `member.email` UNIQUE, `role CHECK IN ('OWNER','MANAGER','STAFF')`, `warehouse UNIQUE(store_id,name)`, `type CHECK IN ('STORE','WAREHOUSE')`, `supplier UNIQUE(store_id,name)`, `lead_time_days >= 0`, `item UNIQUE(store_id,sku)`, `INDEX(store_id,category)`, `stock_policy PK(item_id,warehouse_id)`, `safety_stock NUMERIC(12,3) NOT NULL CHECK >= 0`, `reorder_qty NUMERIC(12,3) NOT NULL CHECK > 0`, `supplier_id NOT NULL`. 모든 id `BIGINT GENERATED BY DEFAULT AS IDENTITY`, FK 전부, 시각 `TIMESTAMPTZ`.
- [ ] **Step 5:** `application.yml` — `spring.jpa.hibernate.ddl-auto=validate`, `open-in-view=false`, datasource `localhost:5432/stockledger`, `jwt.secret=${JWT_SECRET:local-dev-secret-at-least-32-bytes-long!!}`, `jwt.expiration=PT2H`.
- [ ] **Step 6:** `ApplicationContextTest`(`@IntegrationTest`, `contextLoads()`) 작성 후 실행.
  Run: `./gradlew test` → Expected: PASS(Flyway V1 적용, validate 통과).
- [ ] **Step 7:** `docker compose up -d` 후 `./gradlew bootRun`이 기동되는지 확인 후 종료. CLAUDE.md "구조·실행"에 실행법 기록. Commit `chore: 백엔드 골격, PostgreSQL, Flyway V1, 테스트 인프라`.

---

### Task 2: 공통 에러 처리 + 가입·로그인·JWT

**Files:**
- Create: `global/exception/*`, `global/security/*`, `domain/store/*`, `domain/member/{Member,Role,MemberRepository}.java`, `domain/auth/*`, `support/TestFixtures.java`
- Test: `domain/auth/AuthIntegrationTest.java`

**Interfaces:**
- Produces: `ErrorCode` enum(`HttpStatus status`, `String message`) — 이 태스크에서 `INVALID_INPUT(400)`, `UNAUTHORIZED(401)`, `INVALID_CREDENTIALS(401)`, `FORBIDDEN(403)`, `DUPLICATE_EMAIL(409)`. 이후 태스크가 상수를 추가.
- Produces: `BusinessException(ErrorCode)`; `GlobalExceptionHandler`가 `ErrorResponse(code, message)`로 변환. 401/403은 Security의 `AuthenticationEntryPoint`/`AccessDeniedHandler`도 같은 JSON.
- Produces: `record LoginMember(Long memberId, Long storeId, Role role)` — 컨트롤러는 `@AuthenticationPrincipal LoginMember me`.
- Produces: `JwtProvider.createToken(Member): String`, `parse(String): LoginMember`. 클레임 `sub=memberId`, `storeId`, `role`.
- Produces: `Member.normalizeEmail(String): String`(trim + `toLowerCase(Locale.ROOT)`), `Member.isOwner()`.
- Produces: `SecurityConfig` — stateless, `/api/auth/**`, `/swagger-ui/**`, `/v3/api-docs/**` 공개, 나머지 인증. `@EnableMethodSecurity`. 역할은 `ROLE_OWNER` 등 authority.
- Produces: `TestFixtures.signup(MockMvc): Owner`(고유 이메일로 가입+로그인, `record Owner(String token, Long storeId, Long memberId)`), `TestFixtures.bearer(token)`.
- API: `POST /api/auth/signup` body `{storeName, ownerName, email, password}` → 201 `{storeId, memberId}`; `POST /api/auth/login` `{email, password}` → 200 `{accessToken, expiresIn: 7200}`.

- [ ] **Step 1: 실패 테스트** `AuthIntegrationTest`:
  - `signup_매장과_OWNER_생성_후_로그인하면_토큰_발급` — 201, 로그인 200, 토큰으로 `GET /api/members/me`는 Task 3 전이므로 대신 `JwtProvider.parse(token).role() == OWNER`, `storeId` 일치.
  - `signup_이메일_중복은_409` — `"Owner@A.com "`로 가입 후 `"owner@a.com"` 가입 → 409 `DUPLICATE_EMAIL`.
  - `login_이메일_대소문자_공백_무시` — `" OWNER@a.com"`으로 로그인 성공.
  - `login_비밀번호_틀리면_401_INVALID_CREDENTIALS`.
  - `signup_검증_실패는_400` — 빈 storeName, 형식 틀린 email, 8자 미만 password → 400 `INVALID_INPUT`.
  - `토큰_없이_보호된_API_호출하면_401_JSON` — `GET /api/warehouses` → 401, body `code=UNAUTHORIZED`.
- [ ] **Step 2:** Run `./gradlew test --tests '*AuthIntegrationTest'` → FAIL.
- [ ] **Step 3:** 구현. 검증: storeName 1~50, ownerName 1~30, email `@Email` ≤100, password 8~64. BCrypt. `AuthService.signup`은 한 트랜잭션에서 Store + Member(OWNER, active=true) 저장. 비활성 직원 로그인도 `INVALID_CREDENTIALS`(Review Focus 4; 테스트는 Task 3에서).
- [ ] **Step 4:** Run 같은 명령 → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: 가입·로그인·JWT 인증과 공통 에러 응답`.

---

### Task 3: 직원 관리

**Files:**
- Create: `domain/member/{MemberService,MemberController}.java`, `domain/member/dto/*`
- Test: `domain/member/MemberIntegrationTest.java`, `domain/member/MemberTest.java`

**Interfaces:**
- Consumes: `LoginMember`, `TestFixtures.signup`, `ErrorCode`.
- Produces: `TestFixtures.createMember(MockMvc, ownerToken, Role): String token`(직원 등록 후 로그인한 토큰).
- Produces: `Member.changeRole(Role)`, `Member.deactivate()`, `Member.activate()`, `Member.changePassword(String encoded)`.
- 새 ErrorCode: `MEMBER_NOT_FOUND(404)`, `CANNOT_MODIFY_OWNER(400)`, `INVALID_ROLE(400)`, `WRONG_PASSWORD(400)`.
- API: `GET /api/members/me` → `{id, name, email, role, storeId, storeName}`; `PATCH /api/members/me/password` `{currentPassword, newPassword}` → 204; `GET /api/members`(OWNER) → 목록; `POST /api/members`(OWNER) `{name, email, password, role}` → 201 `{id}`; `PATCH /api/members/{id}`(OWNER) `{role?, active?}` → 200.

- [ ] **Step 1: 실패 테스트**
  - `MemberTest`: OWNER 대상 `changeRole`/`deactivate` → `BusinessException(CANNOT_MODIFY_OWNER)`; `changeRole(OWNER)` → `INVALID_ROLE`.
  - `MemberIntegrationTest`:
    - `owner가_staff_등록하면_목록에_보이고_staff_로그인_가능`
    - `직원_등록시_role_OWNER면_400_INVALID_ROLE`
    - `manager가_직원_등록하면_403`, `staff가_직원_목록_조회하면_403`
    - `다른_매장_직원_수정하면_404` (매장 B OWNER가 매장 A 직원 PATCH)
    - `목록에_다른_매장_직원이_안_섞임`
    - `비활성화된_직원은_로그인_401_INVALID_CREDENTIALS` (Review Focus 4)
    - `owner가_자기_자신_비활성화하면_400_CANNOT_MODIFY_OWNER`
    - `비밀번호_변경_후_새_비밀번호로_로그인`, `현재_비밀번호_틀리면_400_WRONG_PASSWORD`
- [ ] **Step 2:** Run `./gradlew test --tests '*Member*'` → FAIL.
- [ ] **Step 3:** 구현. 권한 `@PreAuthorize("hasRole('OWNER')")`. 조회는 `MemberRepository.findByIdAndStoreId`, `findAllByStoreIdOrderByIdAsc`. 이메일 정규화·중복 409 재사용.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: OWNER의 직원 등록·역할 변경·비활성화`.

---

### Task 4: 창고·공급처

**Files:**
- Create: `domain/warehouse/*`, `domain/supplier/*` (+ dto)
- Test: `domain/warehouse/WarehouseIntegrationTest.java`, `domain/supplier/SupplierIntegrationTest.java`

**Interfaces:**
- Consumes: Task 2·3의 인증·픽스처.
- Produces: `WarehouseRepository.findByIdAndStoreId(Long, Long): Optional<Warehouse>`, `SupplierRepository.findByIdAndStoreId(...)` — Task 6이 사용.
- Produces: `TestFixtures.createWarehouse(mvc, token, name): Long`, `createSupplier(mvc, token, name): Long`.
- 새 ErrorCode: `WAREHOUSE_NOT_FOUND(404)`, `DUPLICATE_WAREHOUSE_NAME(409)`, `SUPPLIER_NOT_FOUND(404)`, `DUPLICATE_SUPPLIER_NAME(409)`.
- API: `GET /api/warehouses?active=` / `POST` `{name, type}` / `PATCH /api/warehouses/{id}` `{name?, type?, active?}`. `GET /api/suppliers?active=` / `POST` `{name, leadTimeDays, contact?}` / `PATCH /api/suppliers/{id}`. 조회 전체 역할, 쓰기 `hasAnyRole('OWNER','MANAGER')`. 목록은 페이징 없이 이름순 전체.

- [ ] **Step 1: 실패 테스트** (각 도메인 동일 패턴):
  - `manager가_등록_수정_가능`, `staff는_조회만_가능_쓰기는_403`
  - `같은_매장_이름_중복은_409`, `다른_매장은_같은_이름_허용` (Review Focus 2)
  - `다른_매장_리소스_수정하면_404`, `목록에_다른_매장_데이터_안_섞임`
  - `비활성화하면_active_false_필터로_조회` (`?active=true`면 제외)
  - 공급처: `leadTimeDays_음수는_400`
- [ ] **Step 2:** Run `./gradlew test --tests '*WarehouseIntegrationTest' --tests '*SupplierIntegrationTest'` → FAIL.
- [ ] **Step 3:** 구현. 이름 중복은 `existsByStoreIdAndName`(수정 시 자기 자신 제외)로 먼저 막고, DB 유니크 위반(`DataIntegrityViolationException`)도 409로 매핑.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: 창고·공급처 관리`.

---

### Task 5: 품목 + Querydsl 검색

**Files:**
- Create: `domain/item/*` (+ dto), `global/common/PageResponse.java`
- Test: `domain/item/ItemIntegrationTest.java`, `domain/item/ItemSearchTest.java`

**Interfaces:**
- Produces: `ItemRepository.findByIdAndStoreId(...)` — Task 6이 사용. `ItemRepositoryCustom.search(Long storeId, ItemSearchCondition cond, Pageable pageable): Page<ItemResponse>` (Querydsl 프로젝션, count 쿼리 분리).
- Produces: `record ItemSearchCondition(String keyword, String category, Boolean active)`; `record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages)`.
- Produces: `TestFixtures.createItem(mvc, token, sku, name): Long`.
- 새 ErrorCode: `ITEM_NOT_FOUND(404)`, `DUPLICATE_SKU(409)`.
- API: `GET /api/items?keyword=&category=&active=&page=0&size=20`(size 최대 100) → `PageResponse<ItemResponse>`, `id` 오름차순. `GET /api/items/{id}`. `POST /api/items` `{sku, name, unit, category?}`, `PATCH /api/items/{id}` `{name?, unit?, category?, active?}`(SKU는 수정 불가). 필드 길이: sku ≤50, name ≤100, unit ≤20, category ≤50.

- [ ] **Step 1: 실패 테스트**
  - `ItemSearchTest`(통합, 한 매장에 품목 여러 개 등록): `keyword는_sku와_이름_부분일치_대소문자무시`, `category_정확일치`, `active_필터`, `조건_조합`, `페이징_totalElements와_totalPages`, `다른_매장_품목은_검색_안됨`.
  - `ItemIntegrationTest`: `sku_중복_409_다른매장은_허용`, `staff_등록은_403`, `다른_매장_품목_조회_수정은_404`, `size_101이면_100으로_제한`.
- [ ] **Step 2:** Run `./gradlew test --tests '*Item*'` → FAIL.
- [ ] **Step 3:** 구현. keyword는 `sku.containsIgnoreCase(k).or(name.containsIgnoreCase(k))`, null/blank 조건은 무시(BooleanExpression null 반환).
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: 품목 관리와 Querydsl 동적 검색`.

---

### Task 6: 품목×창고 안전재고 정책

**Files:**
- Create: `domain/item/policy/*` (+ dto), `ItemController`에 정책 엔드포인트 추가(또는 `StockPolicyController`)
- Test: `domain/item/policy/StockPolicyIntegrationTest.java`

**Interfaces:**
- Consumes: `ItemRepository/WarehouseRepository/SupplierRepository.findByIdAndStoreId`.
- Produces: `StockPolicy`(`@IdClass(StockPolicyId)` 또는 `@EmbeddedId`, PK item_id+warehouse_id), `StockPolicyRepository.findAllByItemId(Long)` — 3단계 자동 발주가 재사용.
- API: `GET /api/items/{id}/policies` → `[{warehouseId, warehouseName, supplierId, supplierName, safetyStock, reorderQty}]`; `PUT /api/items/{id}/policies/{warehouseId}` `{supplierId, safetyStock, reorderQty}` → 200(생성·갱신 동일, upsert).
- 수량 검증: `@DecimalMin("0")`(safetyStock), `@DecimalMin(value="0", inclusive=false)`(reorderQty), `@Digits(integer=9, fraction=3)`.

- [ ] **Step 1: 실패 테스트**
  - `정책_생성_후_재설정하면_갱신된다` (PUT 두 번, 목록 1건, 값은 두 번째 것; `safetyStock` `"2.500"` 비교는 `compareTo`)
  - `다른_매장_창고나_공급처를_넣으면_404` (Review Focus 3, 각각 `WAREHOUSE_NOT_FOUND`/`SUPPLIER_NOT_FOUND`)
  - `다른_매장_품목의_정책_조회는_404`
  - `수량_검증_400` — `safetyStock=-1`, `reorderQty=0`, `safetyStock=1.2345` (Review Focus 5)
  - `staff_정책_설정은_403_조회는_200`
- [ ] **Step 2:** Run `./gradlew test --tests '*StockPolicy*'` → FAIL.
- [ ] **Step 3:** 구현. 서비스에서 item·warehouse·supplier를 모두 `findByIdAndStoreId`로 조회해 소속 검증 후 upsert.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** CLAUDE.md 갱신, Commit `feat: 품목×창고 안전재고 정책`.

---

### Task 7: Swagger 마무리 + 전체 검증

**Files:**
- Create: `global/config/OpenApiConfig.java`
- Modify: `CLAUDE.md`, 루트 `README.md`(최소: 소개 한 줄, 실행법)
- Test: `global/config/OpenApiTest.java`

**Interfaces:**
- Produces: Bearer JWT security scheme, 모든 보호 API에 적용. 문서 제목 `재고노트 API`.

- [ ] **Step 1: 실패 테스트** `OpenApiTest` — `GET /v3/api-docs` 200, JSON에 `/api/items`, `/api/auth/signup`, `components.securitySchemes.bearerAuth` 존재.
- [ ] **Step 2:** Run → FAIL. **Step 3:** 구현. **Step 4:** Run → PASS.
- [ ] **Step 5: 전체 검증** — `./gradlew clean test` 전부 PASS. `docker compose up -d && ./gradlew bootRun` 후 `curl -s localhost:8080/v3/api-docs` 200, curl로 가입→로그인→창고·공급처·품목·정책 등록 시나리오 성공.
- [ ] **Step 6:** CLAUDE.md "진행 상황"에서 1단계 완료 표시, 구조·실행·API 요약 갱신. Commit `docs: Swagger 설정과 1단계 마무리`.
