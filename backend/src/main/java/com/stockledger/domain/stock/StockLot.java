package com.stockledger.domain.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 유통기한 관리 품목의 로트(품목×창고×유통기한). 조회 전용 매핑 — 수량 변경은 StockService → LotAllocator의 SQL로만 한다.
 */
@Entity
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockLot {

    @Id
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private Long warehouseId;

    @Column(nullable = false)
    private LocalDate expiresOn;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal onHand;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;
}
