package com.stockledger.domain.stock;

import com.stockledger.domain.stock.strategy.LockStrategyType;
import com.stockledger.support.IntegrationTest;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@TestPropertySource(properties = "stock.lock-strategy=OPTIMISTIC")
class OptimisticStockServiceTest extends StockServiceTestBase {

    @Override
    LockStrategyType expectedStrategy() {
        return LockStrategyType.OPTIMISTIC;
    }
}
