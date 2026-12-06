package com.stockledger.domain.stock;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StockLedgerRepository extends JpaRepository<StockLedger, Long>, StockLedgerRepositoryCustom {

    Optional<StockLedger> findByIdAndStoreId(Long id, Long storeId);

    /** 정정 쌍(원래 행 + 그 정정 행)에 속하지 않은 "살아 있는" 기록이 있는지. 초기재고 허용 판단용. */
    @Query("""
            select count(l) > 0 from StockLedger l
            where l.itemId = :itemId and l.warehouseId = :warehouseId
              and l.reversalOf is null
              and not exists (select 1 from StockLedger c where c.reversalOf = l.id)
            """)
    boolean existsLiveEntry(Long itemId, Long warehouseId);

    boolean existsByReversalOf(Long ledgerId);
}
