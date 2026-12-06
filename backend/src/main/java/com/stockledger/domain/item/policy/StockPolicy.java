package com.stockledger.domain.item.policy;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 품목 × 창고별 안전재고와 기본 발주량. 3단계 자동 발주 배치의 기준이 된다. */
@Entity
@Getter
@IdClass(StockPolicyId.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockPolicy extends BaseTimeEntity {

    @Id
    private Long itemId;

    @Id
    private Long warehouseId;

    @Column(nullable = false)
    private Long supplierId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal safetyStock;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal reorderQty;

    public StockPolicy(Long itemId, Long warehouseId, Long supplierId, BigDecimal safetyStock, BigDecimal reorderQty) {
        this.itemId = itemId;
        this.warehouseId = warehouseId;
        change(supplierId, safetyStock, reorderQty);
    }

    public void change(Long supplierId, BigDecimal safetyStock, BigDecimal reorderQty) {
        this.supplierId = supplierId;
        this.safetyStock = safetyStock;
        this.reorderQty = reorderQty;
    }
}
