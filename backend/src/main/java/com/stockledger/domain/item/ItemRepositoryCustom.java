package com.stockledger.domain.item;

import com.stockledger.domain.item.dto.ItemResponse;
import com.stockledger.domain.item.dto.ItemSearchCondition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ItemRepositoryCustom {

    Page<ItemResponse> search(Long storeId, ItemSearchCondition cond, Pageable pageable);
}
