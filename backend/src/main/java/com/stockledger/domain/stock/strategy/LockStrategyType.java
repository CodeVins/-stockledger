package com.stockledger.domain.stock.strategy;

public enum LockStrategyType {
    /** SELECT ... FOR UPDATE로 행을 잠그고 검사 후 갱신. */
    PESSIMISTIC,
    /** 조건을 건 UPDATE 한 문장으로 검사와 갱신을 동시에. */
    CONDITIONAL,
    /** version 비교 UPDATE, 충돌하면 트랜잭션 전체 재시도. */
    OPTIMISTIC
}
