package com.stockledger.domain.transfer;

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

/** 이동 한 줄. 도착 전에는 receivedQty·lostQty가 null, 도착 후 받은 + 손실 = qty. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransferLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_id")
    private Transfer transfer;

    @Column(nullable = false)
    private Long itemId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal qty;

    @Column(precision = 12, scale = 3)
    private BigDecimal receivedQty;

    @Column(precision = 12, scale = 3)
    private BigDecimal lostQty;

    TransferLine(Transfer transfer, Long itemId, BigDecimal qty) {
        this.transfer = transfer;
        this.itemId = itemId;
        this.qty = qty;
    }

    void receive(BigDecimal received) {
        this.receivedQty = received;
        this.lostQty = qty.subtract(received);
    }
}
