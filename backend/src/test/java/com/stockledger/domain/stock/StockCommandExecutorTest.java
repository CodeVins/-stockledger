package com.stockledger.domain.stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.domain.stock.strategy.OptimisticConflictException;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.support.IntegrationTest;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@IntegrationTest
class StockCommandExecutorTest {

    @Autowired StockCommandExecutor executor;

    @Test
    void 낙관적_충돌이_계속되면_10회_후_STOCK_CONFLICT() {
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> executor.execute(() -> {
            attempts.incrementAndGet();
            throw new OptimisticConflictException();
        }))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.STOCK_CONFLICT);
        assertThat(attempts).hasValue(10);
    }

    @Test
    void 충돌_후_성공하면_결과_반환하고_재시도_횟수_누적() {
        long before = executor.retryCount();
        AtomicInteger attempts = new AtomicInteger();
        String result = executor.execute(() -> {
            if (attempts.incrementAndGet() <= 2) {
                throw new OptimisticConflictException();
            }
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(executor.retryCount() - before).isEqualTo(2);
    }

    @Test
    void 작업은_트랜잭션_안에서_실행된다() {
        assertThat(executor.execute(TransactionSynchronizationManager::isActualTransactionActive)).isTrue();
    }

    @Test
    void 다른_예외는_재시도하지_않는다() {
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> executor.execute(() -> {
            attempts.incrementAndGet();
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        })).isInstanceOf(BusinessException.class);
        assertThat(attempts).hasValue(1);
    }
}
