package com.stockledger.domain.purchase;

import com.stockledger.domain.purchase.dto.PurchaseOrderSearchCondition;
import com.stockledger.domain.purchase.dto.PurchaseOrderSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PurchaseOrderRepositoryCustom {

    Page<PurchaseOrderSummary> search(Long storeId, PurchaseOrderSearchCondition cond, Pageable pageable);
}
