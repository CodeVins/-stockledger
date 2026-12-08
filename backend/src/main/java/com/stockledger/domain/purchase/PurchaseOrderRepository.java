package com.stockledger.domain.purchase;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, PurchaseOrderRepositoryCustom {

    Optional<PurchaseOrder> findByIdAndStoreId(Long id, Long storeId);

    /**
     * 줄 수량만 바뀌는 변경(부분 입고·공급처 반품)도 발주서 version을 올리도록 강제한다.
     * 그러지 않으면 상태가 그대로인 동시 입고 둘이 같은 줄의 received_qty를 덮어써 원장과 어긋난다.
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("select po from PurchaseOrder po where po.id = :id and po.storeId = :storeId")
    Optional<PurchaseOrder> findForChange(@Param("id") Long id, @Param("storeId") Long storeId);
}
