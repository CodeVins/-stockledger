package com.stockledger.domain.item;

import com.stockledger.domain.item.dto.ItemCreateRequest;
import com.stockledger.domain.item.dto.ItemResponse;
import com.stockledger.domain.item.dto.ItemSearchCondition;
import com.stockledger.domain.item.dto.ItemUpdateRequest;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemService {

    private final ItemRepository itemRepository;

    public PageResponse<ItemResponse> search(Long storeId, ItemSearchCondition cond, Pageable pageable) {
        return PageResponse.from(itemRepository.search(storeId, cond, pageable));
    }

    public ItemResponse find(Long storeId, Long id) {
        return ItemResponse.from(get(storeId, id));
    }

    @Transactional
    public ItemResponse create(Long storeId, ItemCreateRequest req) {
        String sku = req.sku().trim();
        if (itemRepository.existsByStoreIdAndSku(storeId, sku)) {
            throw new BusinessException(ErrorCode.DUPLICATE_SKU);
        }
        String barcode = trimToNull(req.barcode());
        if (barcode != null && itemRepository.existsByStoreIdAndBarcode(storeId, barcode)) {
            throw new BusinessException(ErrorCode.DUPLICATE_BARCODE);
        }
        Item saved = itemRepository.save(
                new Item(storeId, sku, req.name().trim(), req.unit().trim(), trimToNull(req.category()), barcode));
        return ItemResponse.from(saved);
    }

    @Transactional
    public ItemResponse update(Long storeId, Long id, ItemUpdateRequest req) {
        Item item = get(storeId, id);
        String barcode = trimToNull(req.barcode());
        if (barcode != null && itemRepository.existsByStoreIdAndBarcodeAndIdNot(storeId, barcode, id)) {
            throw new BusinessException(ErrorCode.DUPLICATE_BARCODE);
        }
        // 바코드: null = 그대로, "" = 지우기
        item.update(trimToNull(req.name()), trimToNull(req.unit()), trimToNull(req.category()),
                req.barcode() == null ? null : (barcode == null ? "" : barcode), req.active());
        return ItemResponse.from(item);
    }

    public Item get(Long storeId, Long id) {
        return itemRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ITEM_NOT_FOUND));
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
