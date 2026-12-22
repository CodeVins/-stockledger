package com.stockledger.domain.warehouse;

import com.stockledger.domain.store.Store;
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

    /** 납품 장소(발주서 인쇄). 선택 입력 */
    @Column(length = 200)
    private String address;

    public Warehouse(Long storeId, String name, WarehouseType type, String address) {
        this.storeId = storeId;
        this.name = name;
        this.type = type;
        this.address = Store.blankToNull(address);
    }

    /** null인 값은 그대로 둔다. address는 공백뿐이면 지운다. */
    public void update(String name, WarehouseType type, Boolean active, String address) {
        if (address != null) {
            this.address = Store.blankToNull(address);
        }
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
