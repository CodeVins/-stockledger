package com.stockledger.domain.stock;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockBalanceRepository extends JpaRepository<StockBalance, StockBalanceId>,
        StockBalanceRepositoryCustom {
}
