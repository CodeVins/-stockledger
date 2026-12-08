package com.stockledger.domain.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.domain.report.dto.MonthlyStockRow;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class MonthlyStockCsvTest {

    private static MonthlyStockRow row(String warehouse, String sku, String name) {
        BigDecimal z = new BigDecimal("0.000");
        return new MonthlyStockRow(1L, sku, name, "kg", 2L, warehouse, new BigDecimal("10.000"), new BigDecimal("0.500"),
                z, z, z, z, z, z, new BigDecimal("-0.500"), new BigDecimal("10.000"), z);
    }

    private static String text(byte[] csv) {
        return new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8);
    }

    @Test
    void 머리글과_수량_형식() {
        String csv = text(MonthlyStockCsv.toCsv(List.of(row("본점", "BEAN", "원두"))));
        assertThat(csv).isEqualTo(
                "창고,SKU,품목,단위,기초,입고,고객반품,이동입고,출고,공급처반품,폐기,이동출고,조정,기말,기말 이동중\r\n"
                        + "본점,BEAN,원두,kg,10,0.5,0,0,0,0,0,0,-0.5,10,0\r\n");
    }

    @Test
    void BOM으로_시작() {
        byte[] csv = MonthlyStockCsv.toCsv(List.of());
        assertThat(Arrays.copyOf(csv, 3)).containsExactly(0xEF, 0xBB, 0xBF);
    }

    @Test
    void 특수문자_품목명은_따옴표_처리() {
        String csv = text(MonthlyStockCsv.toCsv(List.of(row("본점", "BEAN", "원두, \"특\"\n"))));
        assertThat(csv).contains(",\"원두, \"\"특\"\"\n\",");
    }

    @Test
    void 수식으로_시작하는_칸은_작은따옴표() {
        String csv = text(MonthlyStockCsv.toCsv(List.of(row("@창고", "+SKU", "=SUM(A1)"), row("본점", "B", "-커피"))));
        assertThat(csv).contains("'@창고,'+SKU,'=SUM(A1),kg");
        assertThat(csv).contains("본점,B,'-커피,kg,10,0.5,0,0,0,0,0,0,-0.5,10,0");
    }
}
