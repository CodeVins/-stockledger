-- B1 단위 환산: 품목마다 묶음 하나(1박스 = 24개). 재고·원장·주문 수량은 계속 낱개 단위다.
ALTER TABLE item
    ADD COLUMN pack_name VARCHAR(20),
    ADD COLUMN pack_size NUMERIC(12, 3),
    ADD CONSTRAINT ck_item_pack CHECK ((pack_name IS NULL) = (pack_size IS NULL)),
    ADD CONSTRAINT ck_item_pack_size CHECK (pack_size > 0);

-- 줄을 저장할 때 품목의 묶음을 복사한다. 묶음이 있는 줄의 unit_price는 묶음 하나의 가격이다.
ALTER TABLE purchase_order_line
    ADD COLUMN pack_name VARCHAR(20),
    ADD COLUMN pack_size NUMERIC(12, 3),
    ADD CONSTRAINT ck_pol_pack CHECK ((pack_name IS NULL) = (pack_size IS NULL)),
    ADD CONSTRAINT ck_pol_pack_size CHECK (pack_size > 0);
