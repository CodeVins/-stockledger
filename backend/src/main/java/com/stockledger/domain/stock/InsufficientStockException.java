package com.stockledger.domain.stock;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import lombok.Getter;

/** 가용 부족(409 INSUFFICIENT_STOCK) + 어느 품목인지. 여러 품목 업무가 품목 이름을 알려 줄 때 쓴다. */
@Getter
public class InsufficientStockException extends BusinessException {

    private final Long itemId;

    public InsufficientStockException(Long itemId) {
        super(ErrorCode.INSUFFICIENT_STOCK);
        this.itemId = itemId;
    }
}
