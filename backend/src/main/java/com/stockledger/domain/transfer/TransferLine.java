package com.stockledger.domain.transfer;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    /** 유통기한 관리 품목만, 출발한 뒤에 있다. */
    @OneToMany(mappedBy = "line", cascade = CascadeType.ALL)
    @OrderBy("expiresOn")
    private List<TransferLineLot> lots = new ArrayList<>();

    TransferLine(Transfer transfer, Long itemId, BigDecimal qty) {
        this.transfer = transfer;
        this.itemId = itemId;
        this.qty = qty;
    }

    public List<TransferLineLot> getLots() {
        return Collections.unmodifiableList(lots);
    }

    /** 출발 때 정해진 날짜별 수량(유통기한 빠른 순으로 부른다). */
    void addLot(LocalDate expiresOn, BigDecimal qty) {
        lots.add(new TransferLineLot(this, expiresOn, qty));
    }

    void receive(BigDecimal received) {
        this.receivedQty = received;
        this.lostQty = qty.subtract(received);
    }
}
