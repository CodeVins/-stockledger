package com.stockledger.domain.count;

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
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 재고 실사 문서. 상태 규칙과 줄 관리만 여기서 하고, 실재고 조정은 StockCountService가
 * 재고 변경 경로(StockService.applyAll)로 한다. 동시 변경은 행 잠금 + @Version(409 COUNT_CONFLICT).
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockCount extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false)
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StockCountStatus status;

    @Column(length = 200)
    private String memo;

    @Column(nullable = false)
    private Long createdBy;

    private Long completedBy;

    private Instant completedAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "count", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<StockCountLine> lines = new ArrayList<>();

    public static StockCount open(Long storeId, Long warehouseId, Long memberId, String memo) {
        StockCount c = new StockCount();
        c.storeId = storeId;
        c.warehouseId = warehouseId;
        c.status = StockCountStatus.OPEN;
        c.createdBy = memberId;
        c.memo = memo;
        return c;
    }

    public List<StockCountLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    /** 같은 (품목, 유통기한)은 덮어쓴다(센 수량과 book 모두 새로). */
    public void putLine(Long itemId, LocalDate expiresOn, BigDecimal countedQty, BigDecimal bookQty, Long memberId, Instant now) {
        requireOpen();
        StockCountLine line = lines.stream().filter(l -> l.isFor(itemId, expiresOn)).findFirst().orElseGet(() -> {
            StockCountLine l = new StockCountLine(this, itemId, expiresOn);
            lines.add(l);
            return l;
        });
        line.record(countedQty, bookQty, memberId, now);
    }

    /** 지운 줄이 있으면 true. */
    public boolean removeLine(Long itemId, LocalDate expiresOn) {
        requireOpen();
        return lines.removeIf(l -> l.isFor(itemId, expiresOn));
    }

    public void complete(Long memberId, Instant now) {
        requireOpen();
        this.status = StockCountStatus.COMPLETED;
        this.completedBy = memberId;
        this.completedAt = now;
    }

    public void cancel(Long memberId, Instant now) {
        requireOpen();
        this.status = StockCountStatus.CANCELED;
        this.completedBy = memberId;
        this.completedAt = now;
    }

    private void requireOpen() {
        if (status != StockCountStatus.OPEN) {
            throw new BusinessException(ErrorCode.INVALID_COUNT_STATUS);
        }
    }
}
