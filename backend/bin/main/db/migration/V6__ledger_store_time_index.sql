-- 매장 전체 최근 처리 내역(GET /api/ledger): 매장 원장을 최신순으로 50건씩 읽는다.
-- 이 인덱스가 없으면 매장 원장 전체를 정렬한다(4-1에서는 수불부 경로에 이득이 없어 넣지 않았음).
CREATE INDEX idx_ledger_store_time ON stock_ledger (store_id, occurred_at DESC, id DESC);
