package com.stockledger.domain.item.policy;

import com.stockledger.domain.item.policy.dto.StockPolicyResponse;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StockPolicyRepository extends JpaRepository<StockPolicy, StockPolicyId> {

    List<StockPolicy> findAllByItemId(Long itemId);

    /** 호출 전에 itemId가 로그인 매장 소속인지 검증해야 한다. */
    @Query("""
            select new com.stockledger.domain.item.policy.dto.StockPolicyResponse(
                p.warehouseId, w.name, p.supplierId, s.name, p.safetyStock, p.reorderQty)
            from StockPolicy p
              join Warehouse w on w.id = p.warehouseId
              join Supplier s on s.id = p.supplierId
            where p.itemId = :itemId
            order by w.name
            """)
    List<StockPolicyResponse> findResponsesByItemId(Long itemId);
}
