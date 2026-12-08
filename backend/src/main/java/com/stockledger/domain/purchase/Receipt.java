package com.stockledger.domain.purchase;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 입고 문서 한 건(입고 확정 1회). 줄마다 원장 RECEIPT 행(ledgerId)과 연결된다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Receipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(name = "po_id", nullable = false)
    private Long poId;

    @Column(nullable = false)
    private Instant receivedAt;

    @Column(nullable = false)
    private Long createdBy;

    @Column(length = 200)
    private String memo;

    @OneToMany(mappedBy = "receipt", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<ReceiptLine> lines = new ArrayList<>();

    public Receipt(Long storeId, Long poId, Instant receivedAt, Long createdBy, String memo) {
        this.storeId = storeId;
        this.poId = poId;
        this.receivedAt = receivedAt;
        this.createdBy = createdBy;
        this.memo = memo;
    }

    public List<ReceiptLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public ReceiptLine addLine(Long poLineId, BigDecimal qty, Long ledgerId) {
        ReceiptLine line = new ReceiptLine(this, poLineId, qty, ledgerId);
        lines.add(line);
        return line;
    }
}
