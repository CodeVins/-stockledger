package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.LotPart;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 유통기한 관리 품목의 로트 수량을 바꾼다. StockService.applyOne만 부른다(잔액 행을 잠근 뒤 → 로트 행 순서).
 * 로트 행은 항상 (expires_on, id) 순으로 잠가 동시 차감끼리 교착되지 않는다.
 */
@Component
@RequiredArgsConstructor
class LotAllocator {

    private final JdbcTemplate jdbc;

    private record Lot(long id, LocalDate expiresOn, BigDecimal onHand) {
    }

    /** 들어올 때: (품목, 창고, 유통기한) 로트를 만들거나 찾아 더한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public LotPart increase(Long storeId, Long itemId, Long warehouseId, LocalDate expiresOn, BigDecimal qty) {
        jdbc.update("""
                INSERT INTO stock_lot (store_id, item_id, warehouse_id, expires_on) VALUES (?, ?, ?, ?)
                ON CONFLICT (item_id, warehouse_id, expires_on) DO NOTHING
                """, storeId, itemId, warehouseId, Date.valueOf(expiresOn));
        Long id = jdbc.queryForObject("""
                SELECT id FROM stock_lot WHERE item_id = ? AND warehouse_id = ? AND expires_on = ? FOR UPDATE
                """, Long.class, itemId, warehouseId, Date.valueOf(expiresOn));
        jdbc.update("UPDATE stock_lot SET on_hand = on_hand + ?, updated_at = now() WHERE id = ?", qty, id);
        return new LotPart(id, expiresOn, qty);
    }

    /** 정정으로 되돌릴 때: 원래 로트에 다시 더한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public LotPart addTo(Long itemId, Long warehouseId, Long lotId, BigDecimal qty) {
        Lot lot = lockOne(itemId, warehouseId, lotId);
        jdbc.update("UPDATE stock_lot SET on_hand = on_hand + ?, updated_at = now() WHERE id = ?", qty, lot.id());
        return new LotPart(lot.id(), lot.expiresOn(), qty);
    }

    /**
     * 나갈 때. lotId가 있으면 그 로트에서만, 없으면 유통기한 빠른 순으로 나눠 뺀다(skipExpired면 오늘 이전 로트 제외).
     * 모자라면: 지난 로트까지 합하면 충분할 때 EXPIRED_STOCK_ONLY, 아니면 INSUFFICIENT_STOCK.
     * 결과 qty는 음수, 빠른 순.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LotPart> decrease(Long itemId, Long warehouseId, Long lotId, BigDecimal qty, boolean skipExpired,
                                  LocalDate today) {
        if (lotId != null) {
            Lot lot = lockOne(itemId, warehouseId, lotId);
            if (lot.onHand().compareTo(qty) < 0) {
                throw new InsufficientStockException(itemId);
            }
            take(lot.id(), qty);
            return List.of(new LotPart(lot.id(), lot.expiresOn(), qty.negate()));
        }

        List<Lot> lots = jdbc.query("""
                SELECT id, expires_on, on_hand FROM stock_lot
                WHERE item_id = ? AND warehouse_id = ? AND on_hand > 0
                ORDER BY expires_on, id
                FOR UPDATE
                """, (rs, i) -> new Lot(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3)),
                itemId, warehouseId);
        List<Lot> usable = skipExpired ? lots.stream().filter(l -> !l.expiresOn().isBefore(today)).toList() : lots;
        if (sum(usable).compareTo(qty) < 0) {
            if (sum(lots).compareTo(qty) >= 0) {
                throw new InsufficientStockException(itemId, ErrorCode.EXPIRED_STOCK_ONLY);
            }
            throw new InsufficientStockException(itemId);
        }

        List<LotPart> parts = new ArrayList<>();
        BigDecimal left = qty;
        for (Lot lot : usable) {
            if (left.signum() == 0) {
                break;
            }
            BigDecimal part = lot.onHand().min(left);
            take(lot.id(), part);
            parts.add(new LotPart(lot.id(), lot.expiresOn(), part.negate()));
            left = left.subtract(part);
        }
        return parts;
    }

    private Lot lockOne(Long itemId, Long warehouseId, Long lotId) {
        List<Lot> found = jdbc.query("""
                SELECT id, expires_on, on_hand FROM stock_lot WHERE id = ? AND item_id = ? AND warehouse_id = ? FOR UPDATE
                """, (rs, i) -> new Lot(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3)),
                lotId, itemId, warehouseId);
        if (found.isEmpty()) {
            throw new BusinessException(ErrorCode.LOT_NOT_FOUND);
        }
        return found.get(0);
    }

    private void take(long lotId, BigDecimal qty) {
        jdbc.update("UPDATE stock_lot SET on_hand = on_hand - ?, updated_at = now() WHERE id = ?", qty, lotId);
    }

    private static BigDecimal sum(List<Lot> lots) {
        return lots.stream().map(Lot::onHand).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
