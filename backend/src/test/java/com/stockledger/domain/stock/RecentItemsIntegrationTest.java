package com.stockledger.domain.stock;

import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createMember;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.getJson;
import static com.stockledger.support.TestFixtures.newKey;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.patchJson;
import static com.stockledger.support.TestFixtures.postWithKey;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class RecentItemsIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired StockQueryService queryService;

    Owner owner;
    long warehouseId;

    @BeforeEach
    void setUp() throws Exception {
        owner = signup(mvc);
        warehouseId = createWarehouse(mvc, owner.token(), "1호점");
    }

    private long stocked(String sku, String name) throws Exception {
        long id = createItem(mvc, owner.token(), sku, name);
        openStock(mvc, owner.token(), id, warehouseId, "10");
        return id;
    }

    private void issue(String token, long itemId, long wh) throws Exception {
        postWithKey(mvc, token, "/api/issues",
                Map.of("itemId", itemId, "warehouseId", wh, "qty", 1, "purpose", "SALE"), newKey(), 201);
    }

    private List<Long> recent(String token) throws Exception {
        JsonNode res = getJson(mvc, token, "/api/stocks/recent-items?warehouseId=" + warehouseId, 200);
        List<Long> ids = new ArrayList<>();
        res.forEach(r -> ids.add(r.get("itemId").asLong()));
        return ids;
    }

    @Test
    void 내가_처리한_품목_최근순() throws Exception {
        long a = stocked("A", "원두");
        long b = stocked("B", "우유");
        issue(owner.token(), b, warehouseId);
        issue(owner.token(), a, warehouseId);

        JsonNode res = getJson(mvc, owner.token(), "/api/stocks/recent-items?warehouseId=" + warehouseId, 200);
        assertThat(res.get(0).get("itemId").asLong()).isEqualTo(a);
        assertThat(res.get(0).get("available").decimalValue()).isEqualByComparingTo("9");
        assertThat(res.get(0).get("itemName").asText()).isEqualTo("원두");
        assertThat(res.get(1).get("itemId").asLong()).isEqualTo(b);
    }

    @Test
    void 남의_기록은_제외() throws Exception {
        long a = createItem(mvc, owner.token(), "A", "원두");
        String staff = createMember(mvc, owner.token(), "STAFF");
        postWithKey(mvc, staff, "/api/returns",
                Map.of("itemId", a, "warehouseId", warehouseId, "qty", 1, "memo", "반품"), newKey(), 201);

        assertThat(recent(owner.token())).isEmpty();
        assertThat(recent(staff)).containsExactly(a);
    }

    @Test
    void 다른_창고_기록은_제외() throws Exception {
        long other = createWarehouse(mvc, owner.token(), "2호점");
        long a = createItem(mvc, owner.token(), "A", "원두");
        openStock(mvc, owner.token(), a, other, "10");

        assertThat(recent(owner.token())).isEmpty();
    }

    @Test
    void 최대_8개() throws Exception {
        for (int i = 0; i < 10; i++) {
            stocked("S" + i, "품목" + i);
        }
        assertThat(recent(owner.token())).hasSize(8);
    }

    @Test
    void 비활성_품목_제외() throws Exception {
        long a = stocked("A", "원두");
        patchJson(mvc, owner.token(), "/api/items/" + a, Map.of("active", false), 200);
        assertThat(recent(owner.token())).isEmpty();
    }

    @Test
    void 삼십일_지난_기록은_제외() throws Exception {
        stocked("A", "원두");
        Instant later = Instant.now().plus(Duration.ofDays(31));
        assertThat(queryService.recentItems(owner.storeId(), owner.memberId(), warehouseId, later)).isEmpty();
        Instant soon = Instant.now().plus(Duration.ofDays(29));
        assertThat(queryService.recentItems(owner.storeId(), owner.memberId(), warehouseId, soon)).hasSize(1);
    }

    @Test
    void 다른_매장_창고면_404() throws Exception {
        Owner other = signup(mvc);
        long foreign = createWarehouse(mvc, other.token(), "남의 창고");
        getJson(mvc, owner.token(), "/api/stocks/recent-items?warehouseId=" + foreign, 404);
    }
}
