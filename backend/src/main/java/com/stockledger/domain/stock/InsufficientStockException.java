package com.stockledger.domain.stock;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import lombok.Getter;

/** 가용 부족(409 INSUFFICIENT_STOCK, 또는 지난 재고뿐 EXPIRED_STOCK_ONLY) + 어느 품목인지. 여러 품목 업무가 품목 이름을 알려 줄 때 쓴다. */
@Getter
public class InsufficientStockException extends BusinessException {

    private final Long itemId;

    public InsufficientStockException(Long itemId) {
        super(ErrorCode.INSUFFICIENT_STOCK);
        this.itemId = itemId;
    }

    public InsufficientStockException(Long itemId, ErrorCode code) {
        super(code);
        this.itemId = itemId;
    }
}
