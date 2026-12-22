package com.stockledger.domain.warehouse;

import com.stockledger.domain.warehouse.dto.WarehouseCreateRequest;
import com.stockledger.domain.warehouse.dto.WarehouseResponse;
import com.stockledger.domain.warehouse.dto.WarehouseUpdateRequest;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;

    public List<WarehouseResponse> list(Long storeId, Boolean active) {
        List<Warehouse> found = active == null
                ? warehouseRepository.findAllByStoreIdOrderByNameAsc(storeId)
                : warehouseRepository.findAllByStoreIdAndActiveOrderByNameAsc(storeId, active);
        return found.stream().map(WarehouseResponse::from).toList();
    }

    @Transactional
    public WarehouseResponse create(Long storeId, WarehouseCreateRequest req) {
        String name = req.name().trim();
        assertNameAvailable(storeId, name);
        return WarehouseResponse.from(warehouseRepository.save(new Warehouse(storeId, name, req.type(), req.address())));
    }

    @Transactional
    public WarehouseResponse update(Long storeId, Long id, WarehouseUpdateRequest req) {
        Warehouse w = get(storeId, id);
        String name = req.name() == null ? null : req.name().trim();
        if (name != null && !name.equals(w.getName())) {
            assertNameAvailable(storeId, name);
        }
        w.update(name, req.type(), req.active(), req.address());
        return WarehouseResponse.from(w);
    }

    public Warehouse get(Long storeId, Long id) {
        return warehouseRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND));
    }

    private void assertNameAvailable(Long storeId, String name) {
        if (warehouseRepository.existsByStoreIdAndName(storeId, name)) {
            throw new BusinessException(ErrorCode.DUPLICATE_WAREHOUSE_NAME);
        }
    }
}
