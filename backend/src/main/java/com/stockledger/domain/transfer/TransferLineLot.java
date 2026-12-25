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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 이동 줄에 실린 유통기한 하나. 출발할 때 정해지고, 도착 뒤 받은 + 손실 = qty. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransferLineLot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_line_id")
    private TransferLine line;

    @Column(nullable = false)
    private LocalDate expiresOn;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal qty;

    @Column(precision = 12, scale = 3)
    private BigDecimal receivedQty;

    @Column(precision = 12, scale = 3)
    private BigDecimal lostQty;

    TransferLineLot(TransferLine line, LocalDate expiresOn, BigDecimal qty) {
        this.line = line;
        this.expiresOn = expiresOn;
        this.qty = qty;
    }

    void receive(BigDecimal received) {
        this.receivedQty = received;
        this.lostQty = qty.subtract(received);
    }
}
