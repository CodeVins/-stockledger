package com.stockledger.domain.transfer;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, Long>, TransferRepositoryCustom {

    Optional<Transfer> findByIdAndStoreId(Long id, Long storeId);
}
