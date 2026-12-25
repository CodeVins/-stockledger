package com.stockledger.domain.item;

import com.stockledger.domain.item.dto.ItemCreateRequest;
import com.stockledger.domain.item.dto.ItemResponse;
import com.stockledger.domain.item.dto.ItemSearchCondition;
import com.stockledger.domain.item.dto.ItemUpdateRequest;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemService {

    private final ItemRepository itemRepository;
    private final JdbcTemplate jdbc;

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
        Item item = new Item(storeId, sku, req.name().trim(), req.unit().trim(),
                trimToNull(req.category()), barcode, Boolean.TRUE.equals(req.lotTracked()));
        item.changePack(toPack(req.packName(), req.packSize()));
        return ItemResponse.from(itemRepository.save(item));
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
        // 묶음: 둘 다 null = 그대로, 이름만 "" = 지우기, 둘 다 있으면 변경
        if (req.packName() != null || req.packSize() != null) {
            boolean clear = req.packName() != null && req.packName().isBlank() && req.packSize() == null;
            Pack pack = toPack(req.packName(), req.packSize());
            if (pack == null && !clear) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
            item.changePack(pack);
        }
        if (req.lotTracked() != null && req.lotTracked() != item.isLotTracked()) {
            // 재고가 남은 채로 바꾸면 로트 합계 = 실재고가 깨진다. 재고 변경은 모두 품목 행을 FOR SHARE로 읽으므로
            // 품목 행을 먼저 잠그면 진행 중인 변경이 끝난 뒤 잔액을 보고, 새 변경은 이 커밋을 기다린다.
            // 잔액 행은 잠그지 않는다(재고 변경은 잔액 → 품목 순으로 잠가서, 여기서 잡으면 교착)
            jdbc.queryForObject("SELECT id FROM item WHERE id = ? FOR UPDATE", Long.class, id);
            boolean hasStock = jdbc.queryForList("""
                    SELECT on_hand <> 0 OR allocated <> 0 OR in_transit <> 0
                    FROM stock_balance WHERE item_id = ?
                    """, Boolean.class, id).contains(Boolean.TRUE);
            if (hasStock) {
                throw new BusinessException(ErrorCode.LOT_TRACKING_LOCKED);
            }
            item.changeLotTracked(req.lotTracked());
        }
        return ItemResponse.from(item);
    }

    public Item get(Long storeId, Long id) {
        return itemRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ITEM_NOT_FOUND));
    }

    /** 이름·크기가 둘 다 비면 null, 하나만 있으면 400. */
    private static Pack toPack(String name, BigDecimal size) {
        String trimmed = trimToNull(name);
        if ((trimmed == null) != (size == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "묶음은 이름과 수량을 함께 입력해 주세요.");
        }
        return Pack.of(trimmed, size);
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
