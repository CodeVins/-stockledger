package com.stockledger.domain.supplier;

import com.stockledger.domain.supplier.dto.SupplierCreateRequest;
import com.stockledger.domain.supplier.dto.SupplierResponse;
import com.stockledger.domain.supplier.dto.SupplierUpdateRequest;
import com.stockledger.global.security.LoginMember;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/suppliers")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierService supplierService;

    @GetMapping
    public List<SupplierResponse> list(@AuthenticationPrincipal LoginMember me,
                                        @RequestParam(required = false) Boolean active) {
        return supplierService.list(me.storeId(), active);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public SupplierResponse create(@AuthenticationPrincipal LoginMember me,
                                    @Valid @RequestBody SupplierCreateRequest req) {
        return supplierService.create(me.storeId(), req);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public SupplierResponse update(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                    @Valid @RequestBody SupplierUpdateRequest req) {
        return supplierService.update(me.storeId(), id, req);
    }
}
