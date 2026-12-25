package com.stockledger.domain.item.importer;

import com.stockledger.domain.item.Item;
import com.stockledger.domain.item.ItemRepository;
import com.stockledger.domain.item.importer.ItemCsvParser.Row;
import com.stockledger.domain.item.importer.dto.ImportPreview;
import com.stockledger.domain.item.importer.dto.ImportRow;
import com.stockledger.domain.item.importer.dto.ImportStatus;
import com.stockledger.domain.stock.LedgerReason;
import com.stockledger.domain.stock.LedgerType;
import com.stockledger.domain.stock.StockChange;
import com.stockledger.domain.stock.StockCommandExecutor;
import com.stockledger.domain.stock.StockService;
import com.stockledger.domain.warehouse.Warehouse;
import com.stockledger.domain.warehouse.WarehouseService;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import com.stockledger.global.idempotency.IdempotencyService;
import com.stockledger.global.security.LoginMember;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.Set;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 품목 CSV 일괄 등록. 미리보기와 등록이 같은 검증을 쓴다. 등록은 서버가 다시 검증해 오류가 하나라도 있으면
 * 아무것도 만들지 않고(400 IMPORT_INVALID), 그사이 생긴 SKU는 EXISTS로 건너뛴다. 초기재고는 ADJUSTMENT/OPENING 원장.
 */
@Service
@RequiredArgsConstructor
public class ItemImportService {

    private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("uuuu-M-d")
            .withResolverStyle(ResolverStyle.STRICT);

    private final StockCommandExecutor executor;
    private final IdempotencyService idempotency;
    private final StockService stockService;
    private final ItemRepository itemRepository;
    private final WarehouseService warehouseService;

    @Transactional(readOnly = true)
    public ImportPreview preview(Long storeId, byte[] file, Long warehouseId) {
        return validate(storeId, ItemCsvParser.parse(file), warehouseId);
    }

    public ImportPreview importItems(LoginMember me, String key, byte[] file, Long warehouseId) {
        List<Row> rows = ItemCsvParser.parse(file);
        String fingerprint = "POST /api/items/import " + sha256(file) + " " + warehouseId;
        return executor.execute(() -> idempotency.run(me.storeId(), key, fingerprint, ImportPreview.class, () -> {
            ImportPreview p = validate(me.storeId(), rows, warehouseId);
            if (p.errorCount() > 0) {
                throw new ImportInvalidException(p);
            }
            List<StockChange> openings = new ArrayList<>();
            for (ImportRow r : p.rows()) {
                if (r.status() != ImportStatus.NEW) {
                    continue;
                }
                Item item = itemRepository.save(new Item(me.storeId(), r.sku(), r.name(), r.unit(), r.category(),
                        r.barcode(), r.expiresOn() != null));
                if (r.opening() != null && r.opening().signum() > 0) {
                    openings.add(new StockChange(me.storeId(), item.getId(), warehouseId, LedgerType.ADJUSTMENT,
                            LedgerReason.OPENING, r.opening(), null, me.memberId(), "CSV 일괄 등록")
                            .withLot(r.expiresOn(), null));
                }
            }
            if (!openings.isEmpty()) {
                stockService.applyAll(openings);
            }
            return p;
        }));
    }

    private ImportPreview validate(Long storeId, List<Row> rows, Long warehouseId) {
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "등록할 줄이 없습니다.");
        }
        List<String> skus = rows.stream().map(r -> r.cells().get("sku")).filter(s -> !s.isEmpty()).toList();
        List<String> barcodes = rows.stream().map(r -> r.cells().getOrDefault("barcode", ""))
                .filter(s -> !s.isEmpty()).toList();
        Set<String> existingSkus = skus.isEmpty() ? Set.of() : itemRepository.findSkus(storeId, skus);
        // 이미 있는 SKU 줄의 초기재고는 무시되므로 창고를 요구하지 않는다
        boolean hasOpening = rows.stream().anyMatch(r -> !r.cells().getOrDefault("opening", "").isEmpty()
                && !existingSkus.contains(r.cells().get("sku")));
        if (hasOpening) {
            if (warehouseId == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "초기재고를 넣으려면 창고를 골라 주세요.");
            }
            Warehouse w = warehouseService.get(storeId, warehouseId);
            if (!w.isActive()) {
                throw new BusinessException(ErrorCode.INACTIVE_TARGET);
            }
        }
        Set<String> existingBarcodes = barcodes.isEmpty() ? Set.of() : itemRepository.findBarcodes(storeId, barcodes);
        Map<String, Integer> skuLine = new HashMap<>();
        Map<String, Integer> barcodeLine = new HashMap<>();

        List<ImportRow> out = new ArrayList<>();
        int news = 0;
        int exists = 0;
        int errors = 0;
        for (Row row : rows) {
            Map<String, String> c = row.cells();
            String sku = c.get("sku");
            String name = c.get("name");
            String unit = c.get("unit");
            String category = blankToNull(c.get("category"));
            String barcode = blankToNull(c.get("barcode"));
            String openingText = c.getOrDefault("opening", "");
            List<String> errs = new ArrayList<>();
            required(errs, sku, "SKU", 50);
            required(errs, name, "이름", 100);
            required(errs, unit, "단위", 20);
            maxLength(errs, category, "분류", 50);
            maxLength(errs, barcode, "바코드", 50);
            BigDecimal opening = parseOpening(errs, openingText);
            boolean openingInvalid = opening == null && !openingText.isEmpty();
            LocalDate expiresOn = parseExpiry(errs, c.getOrDefault("expiresOn", ""));
            if (!sku.isEmpty()) {
                Integer first = skuLine.putIfAbsent(sku, row.line());
                if (first != null) {
                    errs.add("파일 안에서 SKU가 겹칩니다(" + first + "번째 줄).");
                }
            }
            boolean existing = !sku.isEmpty() && existingSkus.contains(sku);
            // 유통기한은 초기재고의 로트가 된다. 재고 없이 관리만 켜는 것은 품목 화면에서
            if (expiresOn != null && !existing && !openingInvalid && (opening == null || opening.signum() == 0)) {
                errs.add("유통기한은 초기재고와 함께 넣어 주세요.");
            }
            // 이미 있는 품목은 건너뛰므로 그 줄의 바코드는 검사하지 않는다
            if (barcode != null && !existing) {
                Integer first = barcodeLine.putIfAbsent(barcode, row.line());
                if (first != null) {
                    errs.add("파일 안에서 바코드가 겹칩니다(" + first + "번째 줄).");
                } else if (existingBarcodes.contains(barcode)) {
                    errs.add("같은 바코드의 품목이 이미 있습니다.");
                }
            }
            ImportStatus status = !errs.isEmpty() ? ImportStatus.ERROR
                    : existing ? ImportStatus.EXISTS : ImportStatus.NEW;
            switch (status) {
                case NEW -> news++;
                case EXISTS -> exists++;
                case ERROR -> errors++;
            }
            out.add(new ImportRow(row.line(), sku, name, unit, category, barcode, opening, expiresOn, status, errs));
        }
        return new ImportPreview(news, exists, errors, out);
    }

    private static void required(List<String> errs, String value, String label, int max) {
        if (value == null || value.isEmpty()) {
            errs.add(label + "이(가) 비어 있습니다.");
        } else {
            maxLength(errs, value, label, max);
        }
    }

    private static void maxLength(List<String> errs, String value, String label, int max) {
        if (value != null && value.length() > max) {
            errs.add(label + "은(는) " + max + "자까지입니다.");
        }
    }

    private static BigDecimal parseOpening(List<String> errs, String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        try {
            BigDecimal v = new BigDecimal(text.replace(",", ""));
            if (v.signum() >= 0 && v.stripTrailingZeros().scale() <= 3 && v.compareTo(new BigDecimal("1E9")) < 0) {
                return v;
            }
        } catch (NumberFormatException ignored) {
            // 아래 오류로
        }
        errs.add("초기재고는 0 이상 숫자, 소수 셋째 자리까지입니다.");
        return null;
    }

    /** 2027-01-10, 2027.1.10, 2027/1/10. 없는 날짜(2/30)는 오류. */
    private static LocalDate parseExpiry(List<String> errs, String text) {
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text.replace('.', '-').replace('/', '-'), EXPIRY);
        } catch (DateTimeException e) {
            errs.add("유통기한은 2027-01-10처럼 입력해 주세요.");
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
