package com.stockledger.domain.transfer;

import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postWithKey;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.MockMvc;

/** 이동 테스트 공용 도우미. */
final class TransferFixtures {

    private TransferFixtures() {
    }

    /** itemAndQty: itemId, "수량", itemId, "수량", ... */
    static Map<String, Object> requestBody(long from, long to, Object... itemAndQty) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < itemAndQty.length; i += 2) {
            lines.add(Map.of("itemId", itemAndQty[i], "qty", itemAndQty[i + 1]));
        }
        return Map.of("fromWarehouseId", from, "toWarehouseId", to, "memo", "주간 이동", "lines", lines);
    }

    static JsonNode request(MockMvc mvc, String token, int status, long from, long to, Object... itemAndQty)
            throws Exception {
        return postWithKey(mvc, token, "/api/transfers", requestBody(from, to, itemAndQty), newKey(), status);
    }

    static JsonNode action(MockMvc mvc, String token, long id, String action, int status) throws Exception {
        return postWithKey(mvc, token, "/api/transfers/" + id + "/" + action, Map.of(), newKey(), status);
    }

    /** 현재고 목록에서 (품목, 창고) 한 줄. 없으면 null. */
    static JsonNode stockRow(MockMvc mvc, String token, long itemId, long warehouseId) throws Exception {
        for (JsonNode row : getJson(mvc, token, "/api/stocks?warehouseId=" + warehouseId + "&size=100", 200)
                .get("content")) {
            if (row.get("itemId").asLong() == itemId) {
                return row;
            }
        }
        return null;
    }

    static BigDecimal dec(JsonNode node, String field) {
        return node.get(field).decimalValue();
    }
}
