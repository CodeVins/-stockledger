package com.stockledger.domain.stock.strategy;

/** 낙관적 락 충돌. StockCommandExecutor가 잡아서 트랜잭션 전체를 재시도한다. */
public class OptimisticConflictException extends RuntimeException {

    public OptimisticConflictException() {
        super("stock_balance version conflict", null, false, false);
    }
}
