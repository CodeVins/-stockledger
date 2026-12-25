package com.stockledger.domain.purchase;

import com.stockledger.domain.item.Pack;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 안전재고 미달 품목의 발주서 초안을 만든다. 자동 발주 배치(매장마다)와 수동 실행 API가 같이 쓴다.
 * 중복 방지 두 겹: ① 진행 중 발주 줄이 있는 (품목, 창고)는 후보에서 뺀다(수동·자동 불문)
 * ② 동시에 두 번 돌아 ①을 둘 다 통과하면 DB 부분 유니크(uk_pol_auto_open)가 늦은 쪽 트랜잭션을 롤백한다.
 * 묶음이 있는 품목은 정책 수량을 묶음 배수로 올려 주문하고 줄에 묶음을 복사한다(정책 값은 그대로).
 */
@Service
@RequiredArgsConstructor
public class AutoReorderService {

    private final JdbcTemplate jdbc;
    private final PurchaseOrderRepository purchaseOrderRepository;

    private record Candidate(long itemId, long warehouseId, long supplierId, BigDecimal reorderQty, Pack pack) {

        BigDecimal orderQty() {
            return pack == null ? reorderQty : pack.ceil(reorderQty);
        }
    }

    private record Group(long supplierId, long warehouseId) {
    }

    /** 매장 한 곳의 초안을 만들고 만든 발주서 id를 돌려준다(없으면 빈 목록). 매장 단위 트랜잭션. */
    @Transactional
    public List<Long> draftFor(Long storeId) {
        Map<Group, List<Candidate>> groups = new LinkedHashMap<>();
        for (Candidate c : candidates(storeId)) {
            groups.computeIfAbsent(new Group(c.supplierId(), c.warehouseId()), g -> new ArrayList<>()).add(c);
        }
        String memo = "자동 생성 " + LocalDate.now(PurchaseOrderService.KST);
        List<Long> ids = new ArrayList<>();
        groups.forEach((group, lines) -> {
            PurchaseOrder po = PurchaseOrder.draft(storeId, group.supplierId(), group.warehouseId(), true, null,
                    memo);
            lines.forEach(c -> po.addLine(c.itemId(), c.orderQty(), null, c.pack()));
            ids.add(purchaseOrderRepository.saveAndFlush(po).getId());
        });
        return ids;
    }

    /** 정책이 있고, 가용 + 이동중(오는 중인 이동) < 안전재고, 품목·창고·공급처 활성, 진행 중 발주 줄 없음. 결정적 순서. */
    private List<Candidate> candidates(Long storeId) {
        return jdbc.query("""
                SELECT p.item_id, p.warehouse_id, p.supplier_id, p.reorder_qty, i.pack_name, i.pack_size
                FROM stock_policy p
                JOIN item i ON i.id = p.item_id AND i.active
                JOIN warehouse w ON w.id = p.warehouse_id AND w.active
                JOIN supplier s ON s.id = p.supplier_id AND s.active
                LEFT JOIN stock_balance b ON b.item_id = p.item_id AND b.warehouse_id = p.warehouse_id
                WHERE i.store_id = ?
                  AND COALESCE(b.on_hand - b.allocated + b.in_transit, 0) < p.safety_stock
                  AND NOT EXISTS (
                      SELECT 1 FROM purchase_order_line pol
                      JOIN purchase_order po ON po.id = pol.po_id
                      WHERE pol.item_id = p.item_id AND pol.warehouse_id = p.warehouse_id
                        AND po.status IN ('DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED'))
                ORDER BY p.supplier_id, p.warehouse_id, p.item_id
                """, (rs, n) -> new Candidate(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getBigDecimal(4),
                        Pack.of(rs.getString(5), rs.getBigDecimal(6))),
                storeId);
    }
}
