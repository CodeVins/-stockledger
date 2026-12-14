package com.stockledger.domain.count;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 실사 한 줄: 센 수량과 그 순간의 실재고(book). 확정 시 차이 = 센 수량 − book. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockCountLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "count_id")
    private StockCount count;

    @Column(nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private BigDecimal countedQty;

    @Column(nullable = false)
    private BigDecimal bookQty;

    @Column(nullable = false)
    private Long countedBy;

    @Column(nullable = false)
    private Instant countedAt;

    StockCountLine(StockCount count, Long itemId) {
        this.count = count;
        this.itemId = itemId;
    }

    void record(BigDecimal countedQty, BigDecimal bookQty, Long memberId, Instant now) {
        this.countedQty = countedQty;
        this.bookQty = bookQty;
        this.countedBy = memberId;
        this.countedAt = now;
    }

    public BigDecimal getDiff() {
        return countedQty.subtract(bookQty);
    }
}
