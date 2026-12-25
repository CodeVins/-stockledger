package com.stockledger.domain.count;

import com.stockledger.domain.count.dto.StockCountSummary;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockCountRepository extends JpaRepository<StockCount, Long> {

    Optional<StockCount> findByIdAndStoreId(Long id, Long storeId);

    /** 줄 입력용 FOR SHARE: 여러 직원이 동시에 세도 서로 막지 않고, 확정(FOR UPDATE)과는 순서가 정해진다. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<StockCount> findForLineByIdAndStoreId(Long id, Long storeId);

    /** 확정·취소용 FOR UPDATE: 잠근 뒤 줄을 읽어 진행 중이던 입력까지 반영한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockCount> findForUpdateByIdAndStoreId(Long id, Long storeId);

    boolean existsByWarehouseIdAndStatus(Long warehouseId, StockCountStatus status);

    @Query(value = """
            select new com.stockledger.domain.count.dto.StockCountSummary(c.id, c.status, c.warehouseId, w.name,
                c.createdAt,
                (select count(distinct l.itemId) from StockCountLine l where l.count = c),
                (select count(distinct l.itemId) from StockCountLine l where l.count = c and l.countedQty <> l.bookQty))
            from StockCount c join Warehouse w on w.id = c.warehouseId
            where c.storeId = :storeId
              and (:warehouseId is null or c.warehouseId = :warehouseId)
              and (:status is null or c.status = :status)
            order by c.id desc""",
            countQuery = """
            select count(c) from StockCount c
            where c.storeId = :storeId
              and (:warehouseId is null or c.warehouseId = :warehouseId)
              and (:status is null or c.status = :status)""")
    Page<StockCountSummary> search(@Param("storeId") Long storeId, @Param("warehouseId") Long warehouseId,
                                   @Param("status") StockCountStatus status, Pageable pageable);
}
