package com.stockledger.domain.warehouse;

import com.stockledger.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Warehouse extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long storeId;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private WarehouseType type;

    @Column(nullable = false)
    private boolean active = true;

    public Warehouse(Long storeId, String name, WarehouseType type) {
        this.storeId = storeId;
        this.name = name;
        this.type = type;
    }

    /** null인 값은 그대로 둔다. */
    public void update(String name, WarehouseType type, Boolean active) {
        if (name != null) {
            this.name = name;
        }
        if (type != null) {
            this.type = type;
        }
        if (active != null) {
            this.active = active;
        }
    }
}
