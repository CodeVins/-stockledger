package com.stockledger.domain.transfer;

import com.stockledger.domain.transfer.dto.TransferSearchCondition;
import com.stockledger.domain.transfer.dto.TransferSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface TransferRepositoryCustom {

    Page<TransferSummary> search(Long storeId, TransferSearchCondition cond, Pageable pageable);
}
