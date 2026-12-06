# 재고노트 (StockLedger)

소상공인용 발주·재고 관리 미니 ERP. 재고를 원장(이력)에 쌓아서 "왜 이 수량인지"를 언제든 설명할 수 있게 만든다.

- 기획: [PLANNING.md](PLANNING.md)
- 진행 상황과 개발 규칙: [CLAUDE.md](CLAUDE.md)

## 실행

Docker Desktop과 Java 21이 필요하다.

```bash
docker compose up -d          # PostgreSQL 17
cd backend
./gradlew bootRun             # http://localhost:8080/swagger-ui.html
./gradlew test                # Testcontainers로 PostgreSQL을 띄워 통합 테스트
```
