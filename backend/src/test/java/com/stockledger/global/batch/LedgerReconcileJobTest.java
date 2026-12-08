package com.stockledger.global.batch;

import static com.stockledger.global.batch.BatchTestSupport.params;
import static com.stockledger.global.batch.BatchTestSupport.uniqueDate;
import static com.stockledger.support.TestFixtures.createItem;
import static com.stockledger.support.TestFixtures.createWarehouse;
import static com.stockledger.support.TestFixtures.openStock;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class LedgerReconcileJobTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier("ledgerReconcileJob") Job ledgerReconcileJob;

    @Test
    void 불일치가_있어도_COMPLETED_건수를_기록() throws Exception {
        Owner owner = signup(mvc);
        long wh = createWarehouse(mvc, owner.token(), "본점");
        long item = createItem(mvc, owner.token(), "BEAN", "원두");
        openStock(mvc, owner.token(), item, wh, "5");
        jdbc.update("UPDATE stock_balance SET on_hand = on_hand + 1 WHERE item_id = ?", item);

        JobExecution exec = jobLauncher.run(ledgerReconcileJob, params(uniqueDate()));

        assertThat(exec.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        StepExecution step = exec.getStepExecutions().iterator().next();
        assertThat(step.getExecutionContext().getLong("mismatchCount")).isGreaterThanOrEqualTo(1);
    }
}
