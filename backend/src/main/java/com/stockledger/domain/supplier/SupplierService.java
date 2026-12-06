package com.stockledger.domain.supplier;

import com.stockledger.domain.supplier.dto.SupplierCreateRequest;
import com.stockledger.domain.supplier.dto.SupplierResponse;
import com.stockledger.domain.supplier.dto.SupplierUpdateRequest;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SupplierService {

    private final SupplierRepository supplierRepository;

    public List<SupplierResponse> list(Long storeId, Boolean active) {
        List<Supplier> found = active == null
                ? supplierRepository.findAllByStoreIdOrderByNameAsc(storeId)
                : supplierRepository.findAllByStoreIdAndActiveOrderByNameAsc(storeId, active);
        return found.stream().map(SupplierResponse::from).toList();
    }

    @Transactional
    public SupplierResponse create(Long storeId, SupplierCreateRequest req) {
        String name = req.name().trim();
        assertNameAvailable(storeId, name);
        return SupplierResponse.from(
                supplierRepository.save(new Supplier(storeId, name, req.leadTimeDays(), req.contact())));
    }

    @Transactional
    public SupplierResponse update(Long storeId, Long id, SupplierUpdateRequest req) {
        Supplier s = get(storeId, id);
        String name = req.name() == null ? null : req.name().trim();
        if (name != null && !name.equals(s.getName())) {
            assertNameAvailable(storeId, name);
        }
        s.update(name, req.leadTimeDays(), req.contact(), req.active());
        return SupplierResponse.from(s);
    }

    public Supplier get(Long storeId, Long id) {
        return supplierRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SUPPLIER_NOT_FOUND));
    }

    private void assertNameAvailable(Long storeId, String name) {
        if (supplierRepository.existsByStoreIdAndName(storeId, name)) {
            throw new BusinessException(ErrorCode.DUPLICATE_SUPPLIER_NAME);
        }
    }
}
