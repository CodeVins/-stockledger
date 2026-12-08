package com.stockledger.domain.report;

import com.stockledger.domain.report.dto.MonthlyStockRow;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 수불부 CSV: UTF-8 BOM(엑셀 한글), RFC 4180 따옴표, 텍스트 칸 수식 주입 방지. */
public final class MonthlyStockCsv {

    private static final String HEADER =
            "창고,SKU,품목,단위,기초,입고,고객반품,이동입고,출고,공급처반품,폐기,이동출고,조정,기말,기말 이동중";
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private MonthlyStockCsv() {
    }

    public static byte[] toCsv(List<MonthlyStockRow> rows) {
        StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
        for (MonthlyStockRow r : rows) {
            Stream<String> text = Stream.of(r.warehouseName(), r.sku(), r.itemName(), r.unit())
                    .map(MonthlyStockCsv::textCell);
            Stream<String> qty = Stream.of(r.opening(), r.receipt(), r.returnIn(), r.transferIn(), r.issue(),
                            r.returnOut(), r.disposal(), r.transferOut(), r.adjustment(), r.closing(), r.inTransit())
                    .map(MonthlyStockCsv::qty);
            sb.append(Stream.concat(text, qty).collect(Collectors.joining(","))).append("\r\n");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(BOM);
        out.writeBytes(sb.toString().getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static String qty(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    /** = + - @ 로 시작하면 엑셀이 수식으로 해석하므로 ' 를 붙이고, 쉼표·따옴표·줄바꿈이 있으면 따옴표로 감싼다. */
    private static String textCell(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
