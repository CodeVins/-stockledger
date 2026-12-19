package com.stockledger.domain.stock;

import com.stockledger.domain.stock.dto.LotPart;
import java.util.List;

/**
 * 기록된 원장 행(원장 없는 변경이면 빈 목록)과 갱신 직후 잔액. 유통기한 관리 품목은 로트마다 원장 한 행이라
 * 여러 행일 수 있다(lots와 같은 순서).
 */
public record AppliedChange(List<StockLedger> ledgers, BalanceSnapshot balance, List<LotPart> lots) {

    /** 첫 원장 행(없으면 null). 로트로 나뉘지 않는 업무는 이 한 행뿐이다. */
    public StockLedger ledger() {
        return ledgers.isEmpty() ? null : ledgers.get(0);
    }
}
