package com.stockledger.domain.item.importer;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.readJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

@IntegrationTest
class ItemImportIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired com.stockledger.domain.report.LedgerReconcileService reconcile;

    Owner owner;
    long wh;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        wh = createWarehouse(mvc, owner.token(), "본점");
        createItem(mvc, owner.token(), "OLD", "기존 품목");
        postJson(mvc, owner.token(), "/api/items", Map.of("sku", "BC", "name", "바코드 품목", "unit", "개",
                "barcode", "999"), 201);
    }

    @Test
    void 미리보기는_저장하지_않고_NEW_EXISTS_ERROR를_표시() throws Exception {
        String csv = """
                SKU,이름,단위,바코드,초기재고
                NEW1,새 품목,개,,2
                OLD,기존 품목,kg,,5
                ,이름만,개,,
                DUP,하나,개,,
                DUP,둘,개,,
                B2,바코드 겹침,개,999,
                NEG,음수,개,,-1
                """;
        JsonNode p = send("/api/items/import/preview", owner.token(), csv, wh, null, 200);
        assertThat(p.get("newCount").asInt()).isEqualTo(2);
        assertThat(p.get("existsCount").asInt()).isEqualTo(1);
        assertThat(p.get("errorCount").asInt()).isEqualTo(4);
        JsonNode rows = p.get("rows");
        assertThat(rows.get(0).get("status").asText()).isEqualTo("NEW");
        assertThat(rows.get(0).get("line").asInt()).isEqualTo(2);
        assertThat(rows.get(1).get("status").asText()).isEqualTo("EXISTS");
        assertThat(rows.get(2).get("errors").get(0).asText()).contains("SKU");
        assertThat(rows.get(3).get("status").asText()).isEqualTo("NEW"); // 처음 나온 DUP은 정상, 두 번째가 오류
        assertThat(rows.get(4).get("errors").get(0).asText()).contains("겹칩니다");
        assertThat(rows.get(5).get("errors").get(0).asText()).contains("바코드");
        assertThat(rows.get(6).get("errors").get(0).asText()).contains("초기재고");
        assertThat(getJson(mvc, owner.token(), "/api/items?keyword=NEW1", 200).get("content")).isEmpty();
    }

    @Test
    void 오류가_있으면_등록은_400이고_아무것도_안_생긴다() throws Exception {
        String csv = "SKU,이름,단위\nOK1,좋음,개\n,빈칸,개\n";
        JsonNode err = send("/api/items/import", owner.token(), csv, null, newKey(), 400);
        assertThat(err.get("code").asText()).isEqualTo("IMPORT_INVALID");
        assertThat(err.get("preview").get("errorCount").asInt()).isEqualTo(1);
        assertThat(getJson(mvc, owner.token(), "/api/items?keyword=OK1", 200).get("content")).isEmpty();
    }

    @Test
    void 등록은_NEW만_만들고_초기재고는_OPENING_원장() throws Exception {
        String csv = "SKU,이름,단위,분류,바코드,초기재고\nA1,원두,kg,재료,111,3.5\nA2,컵,개,,,\nOLD,기존 품목,kg,,,9\n";
        JsonNode res = send("/api/items/import", owner.token(), csv, wh, newKey(), 201);
        assertThat(res.get("newCount").asInt()).isEqualTo(2);
        assertThat(res.get("existsCount").asInt()).isEqualTo(1);

        JsonNode a1 = getJson(mvc, owner.token(), "/api/items?keyword=111", 200).get("content").get(0);
        assertThat(a1.get("sku").asText()).isEqualTo("A1");
        assertThat(a1.get("category").asText()).isEqualTo("재료");
        JsonNode stock = getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh + "&keyword=A1", 200)
                .get("content").get(0);
        assertThat(stock.get("onHand").decimalValue()).isEqualByComparingTo("3.5");
        JsonNode ledger = getJson(mvc, owner.token(), "/api/stocks/" + a1.get("id").asLong() + "/ledger", 200)
                .get("content").get(0);
        assertThat(ledger.get("reason").asText()).isEqualTo("OPENING");
        // 이미 있던 품목의 초기재고는 무시
        assertThat(getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh + "&keyword=OLD", 200)
                .get("content")).isEmpty();
    }

    @Test
    void 유통기한이_있으면_관리_품목과_로트로_등록() throws Exception {
        String csv = """
                SKU,이름,단위,초기재고,유통기한
                M1,우유,팩,10,2027-01-10
                M2,생크림,팩,4,2027.1.10
                M3,요거트,개,2,2027/1/10
                C1,컵,개,5,
                """;
        JsonNode p = send("/api/items/import", owner.token(), csv, wh, newKey(), 201);
        assertThat(p.get("rows").get(1).get("expiresOn").asText()).isEqualTo("2027-01-10");
        for (String sku : new String[] {"M1", "M2", "M3", "C1"}) {
            JsonNode row = getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh + "&keyword=" + sku, 200)
                    .get("content").get(0);
            boolean lot = sku.startsWith("M");
            assertThat(row.get("lotTracked").asBoolean()).as(sku).isEqualTo(lot);
            assertThat(row.get("nextExpiresOn").asText()).as(sku).isEqualTo(lot ? "2027-01-10" : "null");
        }
        assertThat(reconcile.mismatches(owner.storeId())).isEmpty();
    }

    @Test
    void 유통기한_오류() throws Exception {
        String csv = """
                SKU,이름,단위,초기재고,유통기한
                M1,우유,팩,10,2027-02-30
                M2,생크림,팩,4,내일
                M3,요거트,개,,2027-01-10
                M4,치즈,개,0,2027-01-10
                M5,버터,개,-1,2027-01-10
                """;
        JsonNode rows = send("/api/items/import/preview", owner.token(), csv, wh, null, 200).get("rows");
        for (int i : new int[] {0, 1}) {
            assertThat(rows.get(i).get("errors")).hasSize(1);
            assertThat(rows.get(i).get("errors").get(0).asText()).contains("2027-01-10처럼");
        }
        for (int i : new int[] {2, 3}) {
            assertThat(rows.get(i).get("errors")).hasSize(1);
            assertThat(rows.get(i).get("errors").get(0).asText()).contains("초기재고와 함께");
        }
        assertThat(rows.get(4).get("errors")).hasSize(1);
    }

    @Test
    void 이미_있는_SKU의_유통기한은_무시() throws Exception {
        String csv = "SKU,이름,단위,초기재고,유통기한\nOLD,기존 품목,개,,2027-01-10\n";
        JsonNode p = send("/api/items/import/preview", owner.token(), csv, null, null, 200);
        assertThat(p.get("rows").get(0).get("status").asText()).isEqualTo("EXISTS");
    }

    @Test
    void 초기재고_열이_있는데_창고가_없으면_400() throws Exception {
        String csv = "SKU,이름,단위,초기재고\nA1,원두,kg,3\n";
        assertThat(send("/api/items/import/preview", owner.token(), csv, null, null, 400).get("message").asText())
                .contains("창고");
        // 초기재고 칸이 모두 비어 있으면 창고 없이도 된다
        send("/api/items/import", owner.token(), "SKU,이름,단위,초기재고\nA1,원두,kg,\n", null, newKey(), 201);
    }

    @Test
    void 등록은_다시_검증해_그사이_생긴_SKU를_건너뛴다() throws Exception {
        String csv = "SKU,이름,단위\nRACE,경합,개\nSOLO,혼자,개\n";
        assertThat(send("/api/items/import/preview", owner.token(), csv, null, null, 200).get("newCount").asInt())
                .isEqualTo(2);
        createItem(mvc, owner.token(), "RACE", "먼저 등록");
        JsonNode res = send("/api/items/import", owner.token(), csv, null, newKey(), 201);
        assertThat(res.get("newCount").asInt()).isEqualTo(1);
        assertThat(res.get("rows").get(0).get("status").asText()).isEqualTo("EXISTS");
    }

    @Test
    void 같은_키_재요청은_한_번만_등록() throws Exception {
        String csv = "SKU,이름,단위,초기재고\nK1,하나,개,2\n";
        String key = newKey();
        send("/api/items/import", owner.token(), csv, wh, key, 201);
        JsonNode again = send("/api/items/import", owner.token(), csv, wh, key, 201);
        assertThat(again.get("newCount").asInt()).isEqualTo(1);
        JsonNode stock = getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh + "&keyword=K1", 200)
                .get("content").get(0);
        assertThat(stock.get("onHand").decimalValue()).isEqualByComparingTo("2");
    }

    @Test
    void 이미_있는_SKU의_초기재고는_창고를_요구하지_않고_무시된다() throws Exception {
        String csv = "SKU,이름,단위,초기재고\nOLD,기존 품목,kg,9\nN1,새것,개,\n";
        JsonNode p = send("/api/items/import/preview", owner.token(), csv, null, null, 200);
        assertThat(p.get("rows").get(0).get("status").asText()).isEqualTo("EXISTS");
        send("/api/items/import", owner.token(), csv, null, newKey(), 201);
    }

    @Test
    void 직원은_403() throws Exception {
        String staff = createMember(mvc, owner.token(), "STAFF");
        send("/api/items/import/preview", staff, "SKU,이름,단위\nA,가,개\n", null, null, 403);
    }

    private JsonNode send(String url, String token, String csv, Long warehouseId, String key, int expected)
            throws Exception {
        MockMultipartHttpServletRequestBuilder req = multipart(url).file(new MockMultipartFile("file", "items.csv",
                "text/csv", csv.getBytes(StandardCharsets.UTF_8)));
        req.header("Authorization", "Bearer " + token);
        if (warehouseId != null) {
            req.param("warehouseId", String.valueOf(warehouseId));
        }
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return readJson(mvc.perform(req).andExpect(status().is(expected)).andReturn());
    }
}
