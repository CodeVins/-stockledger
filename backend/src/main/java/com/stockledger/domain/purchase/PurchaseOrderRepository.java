package com.stockledger.domain.purchase;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, PurchaseOrderRepositoryCustom {

    Optional<PurchaseOrder> findByIdAndStoreId(Long id, Long storeId);
}
