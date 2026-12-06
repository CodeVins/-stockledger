package com.stockledger.domain.supplier.dto;

import com.stockledger.domain.supplier.Supplier;

public record SupplierResponse(Long id, String name, int leadTimeDays, String contact, boolean active) {

    public static SupplierResponse from(Supplier s) {
        return new SupplierResponse(s.getId(), s.getName(), s.getLeadTimeDays(), s.getContact(), s.isActive());
    }
}
