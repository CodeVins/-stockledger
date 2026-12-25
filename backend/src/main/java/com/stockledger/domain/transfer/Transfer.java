package com.stockledger.domain.transfer;

import com.stockledger.global.common.BaseTimeEntity;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 재고 이동 문서. 상태 전이와 도착 수량 규칙만 여기서 검사하고, 잔액·원장 변경은 TransferService가
 * 재고 변경 경로(StockService.applyAll)로 한다. 동시 변경은 @Version으로 막는다(늦은 쪽 409 TRANSFER_CONFLICT).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transfer extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false)
    private Long fromWarehouseId;

    @Column(nullable = false)
    private Long toWarehouseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransferStatus status;

    @Column(length = 200)
    private String memo;

    @Column(nullable = false)
    private Long requestedBy;

    @Column(nullable = false)
    private Instant requestedAt;

    private Long shippedBy;
    private Instant shippedAt;
    private Long receivedBy;
    private Instant receivedAt;
    private Long canceledBy;
    private Instant canceledAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "transfer", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<TransferLine> lines = new ArrayList<>();

    public static Transfer request(Long storeId, Long fromWarehouseId, Long toWarehouseId, Long memberId,
                                   Instant now, String memo) {
        if (fromWarehouseId.equals(toWarehouseId)) {
            throw new BusinessException(ErrorCode.SAME_WAREHOUSE_TRANSFER);
        }
        Transfer t = new Transfer();
        t.storeId = storeId;
        t.fromWarehouseId = fromWarehouseId;
        t.toWarehouseId = toWarehouseId;
        t.status = TransferStatus.REQUESTED;
        t.requestedBy = memberId;
        t.requestedAt = now;
        t.memo = memo;
        return t;
    }

    public List<TransferLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public TransferLine addLine(Long itemId, BigDecimal qty) {
        requireStatus(TransferStatus.REQUESTED);
        TransferLine line = new TransferLine(this, itemId, qty);
        lines.add(line);
        return line;
    }

    public void ship(Long memberId, Instant now) {
        requireStatus(TransferStatus.REQUESTED);
        this.status = TransferStatus.SHIPPED;
        this.shippedBy = memberId;
        this.shippedAt = now;
    }

    public void cancel(Long memberId, Instant now) {
        requireStatus(TransferStatus.REQUESTED);
        this.status = TransferStatus.CANCELED;
        this.canceledBy = memberId;
        this.canceledAt = now;
    }

    /**
     * 도착 확정. 모든 줄의 받은 수량을 정확히 한 번씩 받아야 한다(빠지거나 없는 줄이면 INVALID_INPUT).
     * 0 ≤ 받은 ≤ 보낸, 모자란 만큼은 손실(lostQty)로 기록.
     */
    public void receive(Long memberId, Instant now, Map<Long, BigDecimal> receivedByLineId) {
        receive(memberId, now, receivedByLineId, Map.of());
    }

    /**
     * 도착. 날짜별로 실린 줄(lots 있음)은 byLot에 보낸 날짜를 모두, 나머지 줄은 byLine에 한 번씩 있어야 한다.
     * 날짜별 줄의 받은 수량·손실은 날짜 합계.
     */
    public void receive(Long memberId, Instant now, Map<Long, BigDecimal> byLine,
                        Map<Long, Map<LocalDate, BigDecimal>> byLot) {
        requireStatus(TransferStatus.SHIPPED);
        Set<Long> lineIds = lines.stream().map(TransferLine::getId).collect(Collectors.toSet());
        Set<Long> given = new HashSet<>(byLine.keySet());
        given.addAll(byLot.keySet());
        if (!lineIds.equals(given)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        Map<Long, BigDecimal> receivedByLineId = new HashMap<>(byLine);
        for (TransferLine line : lines) {
            Map<LocalDate, BigDecimal> dates = byLot.get(line.getId());
            if (line.getLots().isEmpty()) {
                if (dates != null) {
                    throw new BusinessException(ErrorCode.INVALID_INPUT);
                }
                continue;
            }
            if (byLine.containsKey(line.getId())) {
                throw new BusinessException(ErrorCode.EXPIRY_REQUIRED);
            }
            receivedByLineId.put(line.getId(), receiveLots(line, dates));
        }
        for (TransferLine line : lines) {
            BigDecimal received = receivedByLineId.get(line.getId());
            if (received.signum() < 0) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
            if (received.compareTo(line.getQty()) > 0) {
                throw new BusinessException(ErrorCode.RECEIVED_EXCEEDS_SHIPPED);
            }
        }
        lines.forEach(l -> l.receive(receivedByLineId.get(l.getId())));
        this.status = TransferStatus.RECEIVED;
        this.receivedBy = memberId;
        this.receivedAt = now;
    }

    private static BigDecimal receiveLots(TransferLine line, Map<LocalDate, BigDecimal> dates) {
        if (!line.getLots().stream().map(TransferLineLot::getExpiresOn).collect(Collectors.toSet())
                .equals(dates.keySet())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (TransferLineLot lot : line.getLots()) {
            BigDecimal received = dates.get(lot.getExpiresOn());
            if (received.signum() < 0) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
            if (received.compareTo(lot.getQty()) > 0) {
                throw new BusinessException(ErrorCode.RECEIVED_EXCEEDS_SHIPPED);
            }
            lot.receive(received);
            sum = sum.add(received);
        }
        return sum;
    }

    public boolean hasLoss() {
        return lines.stream().anyMatch(l -> l.getLostQty() != null && l.getLostQty().signum() > 0);
    }

    private void requireStatus(TransferStatus allowed) {
        if (status != allowed) {
            throw new BusinessException(ErrorCode.INVALID_TRANSFER_STATUS);
        }
    }
}
