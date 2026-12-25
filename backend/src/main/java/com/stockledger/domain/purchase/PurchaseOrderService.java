package com.stockledger.domain.purchase;

import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.item.ItemService;
import com.stockledger.domain.item.Pack;
import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.MemberRepository;
import com.stockledger.domain.purchase.dto.PurchaseOrderCreateRequest;
import com.stockledger.domain.purchase.dto.PurchaseOrderDetail;
import com.stockledger.domain.purchase.dto.PurchaseOrderLineRequest;
import com.stockledger.domain.purchase.dto.PurchaseOrderLinesRequest;
import com.stockledger.domain.purchase.dto.PurchaseOrderSearchCondition;
import com.stockledger.domain.purchase.dto.PurchaseOrderSummary;
import com.stockledger.domain.supplier.Supplier;
import com.stockledger.domain.supplier.SupplierService;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.common.PageResponse;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 발주서 작성·줄 수정·확정·취소·마감·조회. 입고·반품(재고 변경)은 PurchaseReceivingService. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseOrderService {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ReceiptRepository receiptRepository;
    private final SupplierService supplierService;
    private final WarehouseService warehouseService;
    private final ItemService itemService;
    private final ItemRepository itemRepository;
    private final MemberRepository memberRepository;

    @Transactional
    public PurchaseOrderDetail create(Long storeId, Long memberId, PurchaseOrderCreateRequest req) {
        assertActive(supplierService.get(storeId, req.supplierId()), warehouseService.get(storeId, req.warehouseId()));
        List<PurchaseOrder.NewLine> lines = toActiveLines(storeId, req.lines());
        PurchaseOrder po = PurchaseOrder.draft(storeId, req.supplierId(), req.warehouseId(), false, memberId,
                trimToNull(req.memo()));
        lines.forEach(l -> po.addLine(l.itemId(), l.qty(), l.unitPrice(), l.pack()));
        purchaseOrderRepository.save(po);
        return flushedDetail(po);
    }

    @Transactional
    public PurchaseOrderDetail replaceLines(Long storeId, Long id, PurchaseOrderLinesRequest req) {
        PurchaseOrder po = get(storeId, id);
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessException(ErrorCode.INVALID_PO_STATUS);
        }
        po.replaceLines(toActiveLines(storeId, req.lines()));
        return flushedDetail(po);
    }

    /** 확정: 공급처·창고·품목이 여전히 활성이고 줄의 묶음 크기가 품목과 같은지 다시 확인하고, 예상 입고일 = 오늘(KST) + 리드타임. */
    @Transactional
    public PurchaseOrderDetail confirm(Long storeId, Long id) {
        PurchaseOrder po = get(storeId, id);
        Supplier supplier = supplierService.get(storeId, po.getSupplierId());
        assertActive(supplier, warehouseService.get(storeId, po.getWarehouseId()));
        Map<Long, Item> items = itemRepository.findAllById(itemIds(po)).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
        if (items.values().stream().anyMatch(i -> !i.isActive())) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }
        po.getLines().forEach(l -> currentPack(items.get(l.getItemId()), l.getPackSize()));
        po.confirm(Instant.now(), LocalDate.now(KST).plusDays(supplier.getLeadTimeDays()));
        return flushedDetail(po);
    }

    @Transactional
    public PurchaseOrderDetail cancel(Long storeId, Long id) {
        PurchaseOrder po = get(storeId, id);
        po.cancel();
        return flushedDetail(po);
    }

    @Transactional
    public PurchaseOrderDetail close(Long storeId, Long id) {
        PurchaseOrder po = get(storeId, id);
        po.close(Instant.now());
        return flushedDetail(po);
    }

    public PurchaseOrderDetail detail(Long storeId, Long id) {
        return toDetail(get(storeId, id));
    }

    public PageResponse<PurchaseOrderSummary> search(Long storeId, PurchaseOrderSearchCondition cond,
                                                     Pageable pageable) {
        return PageResponse.from(purchaseOrderRepository.search(storeId, cond, pageable));
    }

    /** 매장 소속 발주서(아니면 404). 입고·반품 서비스도 이걸 쓴다. */
    public PurchaseOrder get(Long storeId, Long id) {
        return purchaseOrderRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    /** 매장 소속 발주서를 커밋 시 version을 반드시 올리는 모드로 읽는다(입고·반품용). */
    public PurchaseOrder getForChange(Long storeId, Long id) {
        return purchaseOrderRepository.findForChange(id, storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_FOUND));
    }

    /** 변경을 DB에 반영(새 줄 id·version 확정)한 뒤 상세를 만든다. */
    PurchaseOrderDetail flushedDetail(PurchaseOrder po) {
        purchaseOrderRepository.flush();
        return toDetail(po);
    }

    PurchaseOrderDetail toDetail(PurchaseOrder po) {
        Supplier supplier = supplierService.get(po.getStoreId(), po.getSupplierId());
        Warehouse warehouse = warehouseService.get(po.getStoreId(), po.getWarehouseId());
        Map<Long, Item> items = itemRepository.findAllById(itemIds(po)).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
        List<PurchaseOrderDetail.Line> lines = po.getLines().stream().map(l -> {
            Item item = items.get(l.getItemId());
            return new PurchaseOrderDetail.Line(l.getId(), l.getItemId(), item.getSku(), item.getName(),
                    item.getUnit(), l.getOrderedQty(), l.getReceivedQty(), l.getReturnedQty(), l.remaining(), l.getUnitPrice(),
                    item.isLotTracked(), l.getPackName(), l.getPackSize());
        }).toList();

        List<Receipt> receipts = po.getId() == null ? List.of() : receiptRepository.findByPoIdOrderByIdAsc(po.getId());
        Map<Long, String> names = memberRepository.findAllById(
                        receipts.stream().map(Receipt::getCreatedBy).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Member::getId, Member::getName));
        List<PurchaseOrderDetail.ReceiptView> receiptViews = receipts.stream()
                .map(r -> new PurchaseOrderDetail.ReceiptView(r.getId(), r.getReceivedAt(),
                        names.get(r.getCreatedBy()), r.getMemo(),
                        r.getLines().stream()
                                .map(rl -> new PurchaseOrderDetail.ReceiptLineView(rl.getPoLineId(), rl.getQty()))
                                .toList()))
                .toList();

        return new PurchaseOrderDetail(po.getId(), po.getStatus(), po.isAutoGenerated(), supplier.getId(),
                supplier.getName(), supplier.getContact(), warehouse.getId(), warehouse.getName(),
                warehouse.getAddress(), po.getMemo(), po.getOrderedAt(),
                po.getExpectedAt(), po.getClosedAt(), po.getVersion(), lines, receiptViews);
    }

    /** 같은 품목 중복은 400, 다른 매장 품목은 404, 비활성 품목은 409. 묶음 줄은 크기가 현재와 같고(409) 배수여야(400) 한다. */
    private List<PurchaseOrder.NewLine> toActiveLines(Long storeId, List<PurchaseOrderLineRequest> reqs) {
        Set<Long> seen = new HashSet<>();
        for (PurchaseOrderLineRequest r : reqs) {
            if (!seen.add(r.itemId())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
        }
        return reqs.stream().map(r -> {
            Item item = itemService.get(storeId, r.itemId());
            if (!item.isActive()) {
                throw new BusinessException(ErrorCode.INACTIVE_TARGET);
            }
            Pack pack = currentPack(item, r.packSize());
            if (pack != null && !pack.fits(r.qty())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "묶음 주문 수량은 묶음 크기의 배수여야 합니다.");
            }
            return new PurchaseOrder.NewLine(r.itemId(), r.qty(), r.unitPrice(), pack);
        }).toList();
    }

    /** 줄의 묶음 크기가 품목의 현재 묶음과 같으면 그 묶음, 낱개 줄(null)이면 null, 다르면 409. 옛 크기로 주문이 나가지 않게. */
    private static Pack currentPack(Item item, BigDecimal packSize) {
        if (packSize == null) {
            return null;
        }
        Pack pack = item.getPack();
        if (pack == null || !pack.sameSize(packSize)) {
            throw new BusinessException(ErrorCode.PACK_CHANGED);
        }
        return pack;
    }

    private static void assertActive(Supplier supplier, Warehouse warehouse) {
        if (!supplier.isActive() || !warehouse.isActive()) {
            throw new BusinessException(ErrorCode.INACTIVE_TARGET);
        }
    }

    private static List<Long> itemIds(PurchaseOrder po) {
        return po.getLines().stream().map(PurchaseOrderLine::getItemId).filter(Objects::nonNull).toList();
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
