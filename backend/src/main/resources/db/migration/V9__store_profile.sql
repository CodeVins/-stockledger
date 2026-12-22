-- A4 발주서 인쇄: 공급처에 보내는 주문서의 "보내는 곳"과 납품 장소. 모두 선택 입력.
ALTER TABLE store
    ADD COLUMN representative VARCHAR(30),
    ADD COLUMN business_no    VARCHAR(20),
    ADD COLUMN address        VARCHAR(200),
    ADD COLUMN phone          VARCHAR(30);

ALTER TABLE warehouse
    ADD COLUMN address VARCHAR(200);
