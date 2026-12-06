package com.stockledger.domain.supplier;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByIdAndStoreId(Long id, Long storeId);

    List<Supplier> findAllByStoreIdOrderByNameAsc(Long storeId);

    List<Supplier> findAllByStoreIdAndActiveOrderByNameAsc(Long storeId, boolean active);

    boolean existsByStoreIdAndName(Long storeId, String name);
}
