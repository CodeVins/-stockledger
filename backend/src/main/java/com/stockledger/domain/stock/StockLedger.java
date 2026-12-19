package com.stockledger.domain.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** 재고 원장 한 줄. 추가만 하고 수정·삭제하지 않는다(DB 트리거로도 막음). */
@Entity
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockLedger {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LedgerType type;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private LedgerReason reason;

    /** 부호 포함 수량(+ 증가, − 감소). */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal qty;

    @Column(length = 30)
    private String refType;

    private Long refId;

    /** 정정 행이면 되돌린 원래 행의 id. */
    private Long reversalOf;

    /** 유통기한 관리 품목이면 이 행이 바꾼 로트. */
    private Long lotId;

    @Column(nullable = false)
    private Instant occurredAt;

    @Column(nullable = false)
    private Long createdBy;

    @Column(length = 200)
    private String memo;

    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    public StockLedger(Long storeId, Long itemId, Long warehouseId, LedgerType type, LedgerReason reason,
                       BigDecimal qty, Long reversalOf, Instant occurredAt, Long createdBy, String memo,
                       String refType, Long refId, Long lotId) {
        this.lotId = lotId;
        this.storeId = storeId;
        this.itemId = itemId;
        this.warehouseId = warehouseId;
        this.type = type;
        this.reason = reason;
        this.qty = qty;
        this.reversalOf = reversalOf;
        this.occurredAt = occurredAt;
        this.createdBy = createdBy;
        this.memo = memo;
        this.refType = refType;
        this.refId = refId;
    }
}
