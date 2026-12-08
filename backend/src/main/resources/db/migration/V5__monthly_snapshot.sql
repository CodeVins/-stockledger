-- 4-1단계: 월 마감 스냅샷. 그달 말(다음 달 1일 00:00 KST 직전) 실재고 = 그 시각 이전 원장 합계.
-- 끝난 달의 원장은 바뀌지 않으므로(occurred_at = 기록 시각) 한 번 저장하면 그대로 유효하다.
CREATE TABLE monthly_stock_snapshot (
    store_id     BIGINT         NOT NULL REFERENCES store (id),
    item_id      BIGINT         NOT NULL REFERENCES item (id),
    warehouse_id BIGINT         NOT NULL REFERENCES warehouse (id),
    month        DATE           NOT NULL CHECK (EXTRACT(DAY FROM month) = 1),
    closing_qty  NUMERIC(12, 3) NOT NULL,
    created_at   TIMESTAMPTZ    NOT NULL DEFAULT now(),
    PRIMARY KEY (item_id, warehouse_id, month)
);
CREATE INDEX idx_monthly_snapshot_store_month ON monthly_stock_snapshot (store_id, month);
