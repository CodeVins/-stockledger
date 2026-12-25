package com.stockledger.domain.item.importer;

import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 품목 CSV 읽기. 첫 줄은 머리글이고 열은 이름으로 찾는다(순서 자유, 모르는 열은 무시).
 * 인코딩: UTF-8로 엄격하게 읽어 보고 실패하면 MS949(한국어 엑셀 "CSV(쉼표로 분리)" 기본값). BOM은 버린다.
 * 따옴표 규칙은 RFC 4180. 값은 앞뒤 공백을 지우고, 모든 칸이 빈 줄은 건너뛴다.
 */
public final class ItemCsvParser {

    public static final int MAX_ROWS = 1000;

    /** line = 그 행이 시작하는 파일의 실제 줄 번호(머리글이 1). cells 키는 sku·name·unit·category·barcode·opening. */
    public record Row(int line, Map<String, String> cells) {
    }

    private static final Map<String, String> HEADERS = Map.ofEntries(
            Map.entry("sku", "sku"), Map.entry("이름", "name"), Map.entry("name", "name"),
            Map.entry("단위", "unit"), Map.entry("unit", "unit"), Map.entry("분류", "category"),
            Map.entry("category", "category"), Map.entry("바코드", "barcode"), Map.entry("barcode", "barcode"),
            Map.entry("초기재고", "opening"), Map.entry("opening", "opening"),
            Map.entry("유통기한", "expiresOn"), Map.entry("expireson", "expiresOn"));

    private static final List<Map.Entry<String, String>> REQUIRED =
            List.of(Map.entry("sku", "SKU"), Map.entry("name", "이름"), Map.entry("unit", "단위"));

    private ItemCsvParser() {
    }

    public static List<Row> parse(byte[] bytes) {
        List<Record> records = records(decode(bytes));
        if (records.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "빈 파일입니다.");
        }
        List<String> header = records.get(0).cells();
        String[] keys = new String[header.size()];
        for (int i = 0; i < header.size(); i++) {
            keys[i] = HEADERS.get(header.get(i).toLowerCase(Locale.ROOT).replace(" ", ""));
        }
        List<String> present = java.util.Arrays.asList(keys);
        for (Map.Entry<String, String> r : REQUIRED) {
            if (!present.contains(r.getKey())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "머리글에 '" + r.getValue() + "' 열이 없습니다.");
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Record rec : records.subList(1, records.size())) {
            if (rec.cells().stream().allMatch(String::isEmpty)) {
                continue;
            }
            if (rows.size() == MAX_ROWS) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "한 번에 " + MAX_ROWS + "줄까지 올릴 수 있습니다.");
            }
            Map<String, String> cells = new LinkedHashMap<>();
            for (int i = 0; i < keys.length; i++) {
                if (keys[i] != null) {
                    cells.put(keys[i], i < rec.cells().size() ? rec.cells().get(i) : "");
                }
            }
            rows.add(new Row(rec.line(), cells));
        }
        return rows;
    }

    static String decode(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, Charset.forName("MS949"));
        }
        return text.startsWith("﻿") ? text.substring(1) : text;
    }

    private record Record(int line, List<String> cells) {
    }

    /** RFC 4180: 따옴표 안의 쉼표·줄바꿈은 값, "" 는 따옴표 한 개. 줄 끝은 \n·\r\n·\r 모두. */
    private static List<Record> records(String s) {
        List<Record> out = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int start = 1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (c == '\n' || (c == '\r' && (i + 1 >= s.length() || s.charAt(i + 1) != '\n'))) {
                        line++;
                    }
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                cells.add(cell.toString().trim());
                cell.setLength(0);
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') {
                    i++;
                }
                cells.add(cell.toString().trim());
                cell.setLength(0);
                out.add(new Record(start, cells));
                cells = new ArrayList<>();
                line++;
                start = line;
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !cells.isEmpty()) {
            cells.add(cell.toString().trim());
            out.add(new Record(start, cells));
        }
        return out;
    }
}
