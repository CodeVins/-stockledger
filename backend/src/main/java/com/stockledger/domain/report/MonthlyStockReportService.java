package com.stockledger.domain.report;

import static com.stockledger.domain.report.MonthlyStockQuery.monthStart;

import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.purchase.PurchaseOrderService;
import com.stockledger.domain.report.MonthlyStockQuery.Key;
import com.stockledger.domain.report.dto.MonthlyStockRow;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseRepository;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월별 수불부(수량). 기초는 전월 스냅샷이 있으면 스냅샷, 없으면 원장 합계(실시간 집계)로 구한다.
 * 그달 증감은 그달 원장만 읽는다. 끝난 달의 원장은 바뀌지 않으므로 두 경로의 결과는 같다.
 */
@Service
@RequiredArgsConstructor
public class MonthlyStockReportService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("uuuu-MM");

    private final MonthlyStockQuery query;
    private final WarehouseService warehouseService;
    private final WarehouseRepository warehouseRepository;
    private final ItemRepository itemRepository;

    /** yyyy-MM. 형식 오류나 이번 달(KST)보다 뒤는 400. */
    public YearMonth parseMonth(String month) {
        YearMonth m;
        try {
            m = YearMonth.parse(month == null ? "" : month, MONTH);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        if (m.isAfter(YearMonth.now(PurchaseOrderService.KST))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        return m;
    }

    @Transactional(readOnly = true)
    public List<MonthlyStockRow> report(Long storeId, YearMonth month, Long warehouseId) {
        if (warehouseId != null) {
            warehouseService.get(storeId, warehouseId);
        }
        Instant start = monthStart(month);
        Instant end = monthStart(month.plusMonths(1));
        YearMonth prev = month.minusMonths(1);
        Map<Key, BigDecimal> opening = query.hasSnapshot(storeId, prev)
                ? query.openingFromSnapshot(storeId, prev, warehouseId)
                : query.openingFromLedger(storeId, start, warehouseId);
        Map<Key, Map<LedgerType, BigDecimal>> sums = query.monthSums(storeId, start, end, warehouseId);
        // 이번 달이면 end가 미래라 "지금 오는 중인 이동"과 같다.
        Map<Key, BigDecimal> inTransit = query.inTransitAt(storeId, end, warehouseId);

        Set<Key> keys = new HashSet<>(opening.keySet());
        keys.addAll(sums.keySet());
        keys.addAll(inTransit.keySet());
        Map<Long, Item> items = itemRepository.findAllById(keys.stream().map(Key::itemId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Item::getId, Function.identity()));
        Map<Long, Warehouse> warehouses = warehouseRepository.findAllById(
                        keys.stream().map(Key::warehouseId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Warehouse::getId, Function.identity()));

        return keys.stream()
                .map(k -> toRow(k, items.get(k.itemId()), warehouses.get(k.warehouseId()),
                        opening.getOrDefault(k, BigDecimal.ZERO), sums.getOrDefault(k, Map.of()),
                        inTransit.getOrDefault(k, BigDecimal.ZERO)))
                .filter(MonthlyStockReportService::hasAnyQty)
                .sorted(Comparator.comparing(MonthlyStockRow::warehouseName).thenComparing(MonthlyStockRow::sku))
                .toList();
    }

    private static MonthlyStockRow toRow(Key k, Item item, Warehouse wh, BigDecimal opening,
                                         Map<LedgerType, BigDecimal> s, BigDecimal inTransit) {
        BigDecimal net = s.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MonthlyStockRow(k.itemId(), item.getSku(), item.getName(), item.getUnit(), k.warehouseId(),
                wh.getName(), opening, in(s, LedgerType.RECEIPT), in(s, LedgerType.RETURN_IN),
                in(s, LedgerType.TRANSFER_IN), out(s, LedgerType.ISSUE), out(s, LedgerType.RETURN_OUT),
                out(s, LedgerType.DISPOSAL), out(s, LedgerType.TRANSFER_OUT), in(s, LedgerType.ADJUSTMENT),
                opening.add(net), inTransit);
    }

    private static BigDecimal in(Map<LedgerType, BigDecimal> s, LedgerType type) {
        return s.getOrDefault(type, BigDecimal.ZERO);
    }

    private static BigDecimal out(Map<LedgerType, BigDecimal> s, LedgerType type) {
        return in(s, type).negate();
    }

    private static boolean hasAnyQty(MonthlyStockRow r) {
        return r.opening().signum() != 0 || r.closing().signum() != 0 || r.inTransit().signum() != 0
                || r.receipt().signum() != 0 || r.returnIn().signum() != 0 || r.transferIn().signum() != 0
                || r.issue().signum() != 0 || r.returnOut().signum() != 0 || r.disposal().signum() != 0
                || r.transferOut().signum() != 0 || r.adjustment().signum() != 0;
    }
}
