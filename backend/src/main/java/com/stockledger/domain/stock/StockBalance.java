package com.stockledger.domain.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 품목×창고 현재고. 조회 전용 매핑 — 수량 변경은 StockService → StockLockStrategy의 SQL로만 한다.
 */
@Entity
@Immutable
@Getter
@IdClass(StockBalanceId.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockBalance {

    @Id
    private Long itemId;

    @Id
    private Long warehouseId;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal onHand;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal allocated;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal inTransit;

    @Column(nullable = false)
    private long version;

    @Column(nullable = false)
    private Instant updatedAt;

    public BigDecimal getAvailable() {
        return onHand.subtract(allocated);
    }
}
