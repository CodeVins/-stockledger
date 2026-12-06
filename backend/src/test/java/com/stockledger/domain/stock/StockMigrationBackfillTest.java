package com.stockledger.domain.stock;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.support.IntegrationTest;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** V1 시절에 저장된 안전재고 정책도 V2 적용 후 0 잔액 행을 가져야 미달 목록에 나온다. */
@IntegrationTest
class StockMigrationBackfillTest {

    private static final String SCHEMA = "backfill_check";

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).schemas(SCHEMA).defaultSchema(SCHEMA)
                .locations("classpath:db/migration").target(target).cleanDisabled(false).load();
    }

    @Test
    void V1_정책은_V2_적용_후_0_잔액_행을_가진다() {
        flyway("1").clean();
        flyway("1").migrate();
        String s = SCHEMA + ".";
        long store = jdbc.queryForObject("insert into " + s + "store(name, created_at, updated_at) "
                + "values ('매장', now(), now()) returning id", Long.class);
        long item = jdbc.queryForObject("insert into " + s + "item(store_id, sku, name, unit, active, created_at, "
                + "updated_at) values (?, 'MILK', '우유', 'ea', true, now(), now()) returning id", Long.class, store);
        long wh = jdbc.queryForObject("insert into " + s + "warehouse(store_id, name, type, active, created_at, "
                + "updated_at) values (?, '1호점', 'STORE', true, now(), now()) returning id", Long.class, store);
        long sup = jdbc.queryForObject("insert into " + s + "supplier(store_id, name, lead_time_days, active, "
                + "created_at, updated_at) values (?, '상회', 1, true, now(), now()) returning id", Long.class, store);
        jdbc.update("insert into " + s + "stock_policy(item_id, warehouse_id, supplier_id, safety_stock, reorder_qty, "
                + "created_at, updated_at) values (?, ?, ?, 3, 10, now(), now())", item, wh, sup);

        flyway("latest").migrate();

        assertThat(jdbc.queryForObject("select on_hand from " + s + "stock_balance where item_id = ? "
                + "and warehouse_id = ? and store_id = ?", java.math.BigDecimal.class, item, wh, store))
                .isEqualByComparingTo("0");
        flyway("latest").clean();
    }
}
