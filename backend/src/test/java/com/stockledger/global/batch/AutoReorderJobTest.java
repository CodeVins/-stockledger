package com.stockledger.global.batch;

import static com.stockledger.global.batch.BatchTestSupport.params;
import static com.stockledger.global.batch.BatchTestSupport.uniqueDate;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createSupplier;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.postJson;
import static com.stockledger.support.TestFixtures.putJson;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class AutoReorderJobTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier("autoReorderJob") Job autoReorderJob;
    @Autowired ApplicationContext context;

    private record Store(Owner owner, long itemId, long warehouseId) {
    }

    /** 안전재고 5, 재고 0인 품목 하나가 있는 매장. */
    private Store storeBelowSafety() throws Exception {
        Owner owner = signup(mvc);
        long supplier = createSupplier(mvc, owner.token(), "공급처");
        long warehouse = createWarehouse(mvc, owner.token(), "창고");
        long item = createItem(mvc, owner.token(), "SKU", "품목");
        putJson(mvc, owner.token(), "/api/items/" + item + "/policies/" + warehouse,
                Map.of("supplierId", supplier, "safetyStock", "5", "reorderQty", "10"), 200);
        return new Store(owner, item, warehouse);
    }

    private List<Long> autoPoIds(Store s) {
        return jdbc.queryForList("select id from purchase_order where store_id = ? and auto_generated order by id",
                Long.class, s.owner().storeId());
    }

    private JobExecution run(LocalDate date) throws Exception {
        return jobLauncher.run(autoReorderJob, params(date));
    }

    @Test
    void 잡이_미달_매장들에_초안을_만든다() throws Exception {
        Store a = storeBelowSafety();
        Store b = storeBelowSafety();
        JobExecution exec = run(uniqueDate());
        assertThat(exec.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(autoPoIds(a)).hasSize(1);
        assertThat(autoPoIds(b)).hasSize(1);
        StepExecution step = exec.getStepExecutions().iterator().next();
        assertThat(step.getReadCount()).isGreaterThanOrEqualTo(2);
        assertThat(step.getWriteCount()).isEqualTo(step.getReadCount());
    }

    @Test
    void 같은_runDate_두번째_실행은_거부되고_발주서_수_불변() throws Exception {
        Store a = storeBelowSafety();
        LocalDate date = uniqueDate();
        run(date);
        long first = autoPoIds(a).get(0);
        // 초안을 취소해 두면 로직상으론 새로 만들 수 있는 상태 → 막는 건 JobInstance 계층
        postJson(mvc, a.owner().token(), "/api/purchase-orders/" + first + "/cancel", Map.of(), 200);

        assertThatThrownBy(() -> run(date)).isInstanceOf(JobInstanceAlreadyCompleteException.class);
        assertThat(autoPoIds(a)).containsExactly(first);
    }

    @Test
    void 다른_runDate로_다시_돌려도_진행중이라_새_초안_없음() throws Exception {
        Store a = storeBelowSafety();
        run(uniqueDate());
        JobExecution again = run(uniqueDate());
        assertThat(again.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(autoPoIds(a)).hasSize(1);
    }

    @Test
    void 한_매장이_실패해도_다른_매장은_생성() throws Exception {
        Store broken = storeBelowSafety();
        Store healthy = storeBelowSafety();
        // 진행 중이 아닌(CANCELED) 발주에 auto_open=true 줄이 남은 불일치 데이터:
        // 후보 검사는 통과하지만 INSERT가 부분 유니크에 걸려 이 매장 트랜잭션만 실패한다
        long po = jdbc.queryForObject("""
                insert into purchase_order(store_id, supplier_id, warehouse_id, status, auto_generated)
                select ?, supplier_id, ?, 'CANCELED', true from stock_policy where item_id = ? returning id
                """, Long.class, broken.owner().storeId(), broken.warehouseId(), broken.itemId());
        jdbc.update("""
                insert into purchase_order_line(po_id, item_id, warehouse_id, ordered_qty, auto_open)
                values (?, ?, ?, 1, true)
                """, po, broken.itemId(), broken.warehouseId());

        JobExecution exec = run(uniqueDate());
        assertThat(exec.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(exec.getStepExecutions().iterator().next().getWriteSkipCount()).isGreaterThanOrEqualTo(1);
        assertThat(autoPoIds(broken)).containsExactly(po);
        assertThat(autoPoIds(healthy)).hasSize(1);
    }

    @Test
    void 테스트에서는_스케줄러가_꺼져_있다() {
        assertThat(context.getBeanNamesForType(BatchScheduler.class)).isEmpty();
    }
}
