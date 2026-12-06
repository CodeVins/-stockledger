package com.stockledger.domain.warehouse;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    Optional<Warehouse> findByIdAndStoreId(Long id, Long storeId);

    List<Warehouse> findAllByStoreIdOrderByNameAsc(Long storeId);

    List<Warehouse> findAllByStoreIdAndActiveOrderByNameAsc(Long storeId, boolean active);

    boolean existsByStoreIdAndName(Long storeId, String name);
}
