package com.stockledger.domain.stock.concurrency;

import com.stockledger.support.IntegrationTest;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@TestPropertySource(properties = "stock.lock-strategy=PESSIMISTIC")
class PessimisticConcurrencyTest extends StockConcurrencyTestBase {
}
