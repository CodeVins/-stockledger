package com.stockledger.domain.item.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.domain.item.importer.ItemCsvParser.Row;
import com.stockledger.global.exception.BusinessException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ItemCsvParserTest {

    private static final String CSV = "SKU,이름,단위,분류,바코드,초기재고\r\nBEAN,원두,kg,재료,880,3.5\r\nMILK,우유 1L,팩,,,\r\n";

    @Test
    void UTF8_BOM과_CP949가_같은_결과() {
        byte[] utf8Bom = ("﻿" + CSV).getBytes(StandardCharsets.UTF_8);
        byte[] cp949 = CSV.getBytes(Charset.forName("MS949"));
        List<Row> a = ItemCsvParser.parse(utf8Bom);
        assertThat(a).isEqualTo(ItemCsvParser.parse(cp949));
        assertThat(a).hasSize(2);
        assertThat(a.get(0)).isEqualTo(new Row(2, Map.of("sku", "BEAN", "name", "원두", "unit", "kg",
                "category", "재료", "barcode", "880", "opening", "3.5")));
        assertThat(a.get(1).line()).isEqualTo(3);
        assertThat(a.get(1).cells().get("name")).isEqualTo("우유 1L");
        assertThat(a.get(1).cells().get("category")).isEmpty();
    }

    @Test
    void 따옴표_안의_쉼표와_줄바꿈과_두겹따옴표() {
        String csv = "sku,name,unit\n\"A,1\",\"줄\n바꿈\",\"5\"\"\"\nB,b,개\n";
        List<Row> rows = ItemCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));
        assertThat(rows.get(0).cells()).containsEntry("sku", "A,1").containsEntry("name", "줄\n바꿈")
                .containsEntry("unit", "5\"");
        // 따옴표 안 줄바꿈이 있어도 다음 행의 줄 번호는 파일의 실제 줄
        assertThat(rows.get(1).line()).isEqualTo(4);
    }

    @Test
    void 머리글_순서가_달라도_이름으로_찾고_모르는_열은_무시() {
        String csv = "메모,단위,이름,SKU\n아무거나,개,컵,CUP\n";
        Row row = ItemCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8)).get(0);
        assertThat(row.cells()).isEqualTo(Map.of("unit", "개", "name", "컵", "sku", "CUP"));
    }

    @Test
    void 빈_줄은_건너뛴다() {
        String csv = "SKU,이름,단위\n\nA,가,개\n , , \nB,나,개";
        List<Row> rows = ItemCsvParser.parse(csv.getBytes(StandardCharsets.UTF_8));
        assertThat(rows).extracting(Row::line).containsExactly(3, 5);
    }

    @Test
    void 필수_머리글이_없거나_빈_파일이면_INVALID_INPUT() {
        assertThatThrownBy(() -> ItemCsvParser.parse("SKU,이름\nA,가\n".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("단위");
        assertThatThrownBy(() -> ItemCsvParser.parse(new byte[0])).isInstanceOf(BusinessException.class);
    }

    @Test
    void 줄이_1000개를_넘으면_INVALID_INPUT() {
        StringBuilder sb = new StringBuilder("SKU,이름,단위\n");
        for (int i = 0; i < 1001; i++) {
            sb.append("S").append(i).append(",n,개\n");
        }
        assertThatThrownBy(() -> ItemCsvParser.parse(sb.toString().getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("1000");
    }
}
