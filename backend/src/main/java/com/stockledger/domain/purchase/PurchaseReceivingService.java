package com.stockledger.domain.purchase;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockledger.domain.purchase.dto.ReceiptLineRequest;
import com.stockledger.domain.purchase.dto.ReceiptRequest;
import com.stockledger.domain.purchase.dto.ReceiptResponse;
import com.stockledger.domain.purchase.dto.SupplierReturnRequest;
import com.stockledger.domain.stock.dto.MovementResponse;
import com.stockledger.domain.stock.AppliedChange;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.stock.StockChange;
import com.stockledger.domain.stock.StockCommandExecutor;
import com.stockledger.domain.stock.StockService;
import com.stockledger.global.idempotency.IdempotencyService;
import com.stockledger.global.security.LoginMember;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 발주 기준 입고·공급처 반품. 2단계 재고 경로를 그대로 탄다:
 * executor(트랜잭션) → idempotency(같은 키 1회) → 발주서 처리 → StockService.apply.
 * 다른 키로 동시에 오면 발주서 @Version으로 늦은 쪽이 409 PO_CONFLICT(재시도 없음).
 */
@Service
@RequiredArgsConstructor
public class PurchaseReceivingService {

    static final String REF_RECEIPT = "RECEIPT";
    static final String REF_PO_LINE = "PURCHASE_ORDER_LINE";

    private final StockCommandExecutor executor;
    private final IdempotencyService idempotency;
    private final StockService stockService;
    private final PurchaseOrderService purchaseOrderService;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ReceiptRepository receiptRepository;
    private final ObjectMapper objectMapper;

    /** 입고 확정: receipt 1건 + 줄마다 원장 RECEIPT(+). 품목이 비활성이어도 허용(물건은 이미 도착). */
    public ReceiptResponse receive(LoginMember me, String key, Long poId, ReceiptRequest req) {
        return run(me, key, "/api/purchase-orders/" + poId + "/receipts", req, ReceiptResponse.class, () -> {
            PurchaseOrder po = purchaseOrderService.getForChange(me.storeId(), poId);
            String memo = trimToNull(req.memo());
            Receipt receipt = receiptRepository.save(
                    new Receipt(me.storeId(), poId, Instant.now(), me.memberId(), memo));
            List<ReceiptResponse.Line> lines = new ArrayList<>();
            for (ReceiptLineRequest r : req.lines()) {
                PurchaseOrderLine line = po.receive(r.lineId(), r.qty());
                AppliedChange applied = stockService.apply(new StockChange(me.storeId(), line.getItemId(),
                        line.getWarehouseId(), LedgerType.RECEIPT, null, r.qty(), null, me.memberId(), memo,
                        REF_RECEIPT, receipt.getId()).withLot(r.expiresOn(), null));
                receipt.addLine(line.getId(), r.qty(), applied.ledger().getId());
                lines.add(new ReceiptResponse.Line(line.getId(), r.qty(), line.remaining(),
                        applied.ledger().getId()));
            }
            purchaseOrderRepository.flush();
            return new ReceiptResponse(receipt.getId(), poId, po.getStatus(), lines);
        });
    }

    /** 공급처 반품: 원장 RETURN_OUT(−), 발주서 상태는 그대로. 가용 재고가 모자라면 409 INSUFFICIENT_STOCK. */
    public MovementResponse returnToSupplier(LoginMember me, String key, Long poId, SupplierReturnRequest req) {
        return run(me, key, "/api/purchase-orders/" + poId + "/returns", req, MovementResponse.class, () -> {
            PurchaseOrder po = purchaseOrderService.getForChange(me.storeId(), poId);
            PurchaseOrderLine line = po.returnToSupplier(req.lineId(), req.qty());
            AppliedChange applied = stockService.apply(new StockChange(me.storeId(), line.getItemId(),
                    line.getWarehouseId(), LedgerType.RETURN_OUT, null, req.qty().negate(), null, me.memberId(),
                    req.memo().trim(), REF_PO_LINE, line.getId()));
            purchaseOrderRepository.flush();
            return MovementResponse.from(applied);
        });
    }

    private <T> T run(LoginMember me, String key, String path, Object request, Class<T> type, Supplier<T> work) {
        String fingerprint = "POST " + path + " " + toJson(request);
        return executor.execute(() -> idempotency.run(me.storeId(), key, fingerprint, type, work));
    }

    private String toJson(Object request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
