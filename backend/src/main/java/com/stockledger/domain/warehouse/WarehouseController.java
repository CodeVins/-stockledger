package com.stockledger.domain.warehouse;

import com.stockledger.domain.warehouse.dto.WarehouseCreateRequest;
import com.stockledger.domain.warehouse.dto.WarehouseResponse;
import com.stockledger.domain.warehouse.dto.WarehouseUpdateRequest;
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
@RequestMapping("/api/warehouses")
@RequiredArgsConstructor
public class WarehouseController {

    private final WarehouseService warehouseService;

    @GetMapping
    public List<WarehouseResponse> list(@AuthenticationPrincipal LoginMember me,
                                        @RequestParam(required = false) Boolean active) {
        return warehouseService.list(me.storeId(), active);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public WarehouseResponse create(@AuthenticationPrincipal LoginMember me,
                                    @Valid @RequestBody WarehouseCreateRequest req) {
        return warehouseService.create(me.storeId(), req);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public WarehouseResponse update(@AuthenticationPrincipal LoginMember me, @PathVariable Long id,
                                    @Valid @RequestBody WarehouseUpdateRequest req) {
        return warehouseService.update(me.storeId(), id, req);
    }
}
