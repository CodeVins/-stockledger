package com.stockledger.domain.stock;

import com.stockledger.domain.stock.strategy.OptimisticConflictException;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재고 명령을 트랜잭션으로 실행한다. 낙관적 락 충돌이면 트랜잭션 전체(멱등성 기록 포함)를
 * 최대 MAX_ATTEMPTS번 다시 실행하고, 소진되면 STOCK_CONFLICT.
 */
@Component
public class StockCommandExecutor {

    static final int MAX_ATTEMPTS = 10;

    private final TransactionTemplate tx;
    private final AtomicLong retries = new AtomicLong();

    public StockCommandExecutor(PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
    }

    public <T> T execute(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return tx.execute(status -> work.get());
            } catch (OptimisticConflictException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw new BusinessException(ErrorCode.STOCK_CONFLICT);
                }
                retries.incrementAndGet();
                backoff(attempt);
            }
        }
    }

    /** 누적 재시도 횟수(벤치마크용). */
    public long retryCount() {
        return retries.get();
    }

    private static void backoff(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(5, 21) * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.STOCK_CONFLICT);
        }
    }
}
