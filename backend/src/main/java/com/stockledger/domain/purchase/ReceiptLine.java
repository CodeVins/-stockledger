package com.stockledger.domain.purchase;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReceiptLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receipt_id")
    private Receipt receipt;

    @Column(nullable = false)
    private Long poLineId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal qty;

    /** 이 입고로 생긴 원장 RECEIPT 행. */
    @Column(nullable = false)
    private Long ledgerId;

    ReceiptLine(Receipt receipt, Long poLineId, BigDecimal qty, Long ledgerId) {
        this.receipt = receipt;
        this.poLineId = poLineId;
        this.qty = qty;
        this.ledgerId = ledgerId;
    }
}
