package com.stockledger.domain.item.policy;

import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.item.policy.dto.StockPolicyRequest;
import com.stockledger.domain.item.policy.dto.StockPolicyResponse;
import com.stockledger.domain.supplier.Supplier;
import com.stockledger.domain.supplier.SupplierService;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StockPolicyService {

    private final StockPolicyRepository stockPolicyRepository;
    private final ItemService itemService;
    private final WarehouseService warehouseService;
    private final SupplierService supplierService;

    public List<StockPolicyResponse> list(Long storeId, Long itemId) {
        itemService.get(storeId, itemId);
        return stockPolicyRepository.findResponsesByItemId(itemId);
    }

    /** 품목·창고·공급처가 모두 로그인 매장 소속인지 확인한 뒤 생성 또는 갱신한다. */
    @Transactional
    public StockPolicyResponse upsert(Long storeId, Long itemId, Long warehouseId, StockPolicyRequest req) {
        itemService.get(storeId, itemId);
        Warehouse warehouse = warehouseService.get(storeId, warehouseId);
        Supplier supplier = supplierService.get(storeId, req.supplierId());

        StockPolicy policy = stockPolicyRepository.findById(new StockPolicyId(itemId, warehouseId))
                .orElse(null);
        if (policy == null) {
            policy = stockPolicyRepository.save(
                    new StockPolicy(itemId, warehouseId, supplier.getId(), req.safetyStock(), req.reorderQty()));
        } else {
            policy.change(supplier.getId(), req.safetyStock(), req.reorderQty());
        }
        return new StockPolicyResponse(warehouseId, warehouse.getName(), supplier.getId(), supplier.getName(),
                policy.getSafetyStock(), policy.getReorderQty());
    }
}
