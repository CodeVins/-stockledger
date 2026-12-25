package com.stockledger.domain.stock;

import static com.stockledger.domain.stock.LotTestSupport.TODAY;
import static com.stockledger.domain.stock.LotTestSupport.body;
import static com.stockledger.domain.stock.LotTestSupport.createLotItem;
import static com.stockledger.domain.stock.LotTestSupport.returnIn;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.domain.stock.dto.ExpiringLotRow;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class LotQueryIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired LotQueryService lotQueryService;

    Owner owner;
    long x;
    long wh;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        x = createLotItem(mvc, owner.token(), "MILK", "우유");
        wh = createWarehouse(mvc, owner.token(), "1호점");
    }

    @Test
    void 만료_임박_경계() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 1, TODAY.minusDays(1));
        returnIn(mvc, owner.token(), x, wh, 2, TODAY);
        returnIn(mvc, owner.token(), x, wh, 3, TODAY.plusDays(3));
        returnIn(mvc, owner.token(), x, wh, 4, TODAY.plusDays(4));

        List<ExpiringLotRow> rows = lotQueryService.expiring(owner.storeId(), wh, TODAY);

        assertThat(rows).extracting(ExpiringLotRow::expiresOn)
                .containsExactly(TODAY.minusDays(1), TODAY, TODAY.plusDays(3));
        assertThat(rows).extracting(ExpiringLotRow::status).containsExactly("EXPIRED", "SOON", "SOON");
        assertThat(rows.get(0).itemName()).isEqualTo("우유");
    }

    @Test
    void 만료_API_창고_없이_매장_전체() throws Exception {
        long other = createWarehouse(mvc, owner.token(), "2호점");
        returnIn(mvc, owner.token(), x, wh, 1, TODAY.minusDays(1));
        returnIn(mvc, owner.token(), x, other, 1, TODAY.plusDays(1));
        assertThat(getJson(mvc, owner.token(), "/api/lots/expiring", 200)).hasSize(2);
        assertThat(getJson(mvc, owner.token(), "/api/lots/expiring?warehouseId=" + other, 200)).hasSize(1);
    }

    @Test
    void 품목_로트_목록_0인_로트_제외() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 1, TODAY.plusDays(2));
        returnIn(mvc, owner.token(), x, wh, 5, TODAY.plusDays(9));
        postWithKey(mvc, owner.token(), "/api/issues", body(x, wh, 1, "purpose", "SALE"), newKey(), 201);

        JsonNode lots = getJson(mvc, owner.token(), "/api/stocks/" + x + "/lots?warehouseId=" + wh, 200);

        assertThat(lots).hasSize(1);
        assertThat(lots.get(0).get("expiresOn").asText()).isEqualTo(TODAY.plusDays(9).toString());
        assertThat(lots.get(0).get("onHand").decimalValue()).isEqualByComparingTo("5");
        assertThat(lots.get(0).get("status").asText()).isEqualTo("OK");
    }

    @Test
    void 현재고_행에_가장_빠른_유통기한과_지난_수량() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 2, TODAY.minusDays(2));
        returnIn(mvc, owner.token(), x, wh, 5, TODAY.plusDays(9));

        JsonNode row = getJson(mvc, owner.token(), "/api/stocks?warehouseId=" + wh, 200).get("content").get(0);

        assertThat(row.get("lotTracked").asBoolean()).isTrue();
        assertThat(row.get("nextExpiresOn").asText()).isEqualTo(TODAY.minusDays(2).toString());
        assertThat(row.get("expiredQty").decimalValue()).isEqualByComparingTo("2");
    }

    @Test
    void 원장_행에_유통기한() throws Exception {
        returnIn(mvc, owner.token(), x, wh, 2, TODAY.plusDays(9));
        JsonNode row = getJson(mvc, owner.token(), "/api/stocks/" + x + "/ledger", 200).get("content").get(0);
        assertThat(row.get("expiresOn").asText()).isEqualTo(TODAY.plusDays(9).toString());
    }

    @Test
    void 여러_품목_로트() throws Exception {
        long y = createLotItem(mvc, owner.token(), "YOG", "요거트");
        returnIn(mvc, owner.token(), x, wh, 2, TODAY.plusDays(9));
        returnIn(mvc, owner.token(), x, wh, 3, TODAY.minusDays(1));
        returnIn(mvc, owner.token(), y, wh, 1, TODAY.plusDays(4));
        Owner other = signup(mvc);
        long otherItem = createLotItem(mvc, other.token(), "MILK", "남의 우유");
        long otherWh = createWarehouse(mvc, other.token(), "남의 창고");
        returnIn(mvc, other.token(), otherItem, otherWh, 1, TODAY.plusDays(4));

        String url = "/api/lots?warehouseId=" + wh + "&itemIds=";
        JsonNode rows = getJson(mvc, owner.token(), url + x + "," + otherItem, 200);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("itemId").asLong()).isEqualTo(x);
        assertThat(rows.get(0).get("expiresOn").asText()).isEqualTo(TODAY.minusDays(1).toString());
        assertThat(rows.get(0).get("status").asText()).isEqualTo("EXPIRED");
        assertThat(rows.get(1).get("onHand").decimalValue()).isEqualByComparingTo("2");
        assertThat(getJson(mvc, owner.token(), url + x + "," + y, 200)).hasSize(3);
        getJson(mvc, owner.token(), "/api/lots?warehouseId=" + otherWh + "&itemIds=" + x, 404);
        String many = java.util.stream.IntStream.rangeClosed(1, 101).mapToObj(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
        getJson(mvc, owner.token(), url + many, 400);
    }

    @Test
    void 다른_매장_창고_404() throws Exception {
        Owner other = signup(mvc);
        long foreign = createWarehouse(mvc, other.token(), "남의 창고");
        getJson(mvc, owner.token(), "/api/lots/expiring?warehouseId=" + foreign, 404);
        getJson(mvc, owner.token(), "/api/stocks/" + x + "/lots?warehouseId=" + foreign, 404);
    }
}
