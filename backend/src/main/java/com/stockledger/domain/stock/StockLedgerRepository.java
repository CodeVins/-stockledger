package com.stockledger.domain.stock;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockLedgerRepository extends JpaRepository<StockLedger, Long>, StockLedgerRepositoryCustom {

    Optional<StockLedger> findByIdAndStoreId(Long id, Long storeId);

    boolean existsByItemIdAndWarehouseId(Long itemId, Long warehouseId);

    boolean existsByReversalOf(Long ledgerId);
}
