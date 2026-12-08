package com.stockledger.global.batch;

import static com.stockledger.global.batch.BatchTestSupport.uniqueDate;
import static com.stockledger.support.TestFixtures.signup;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockledger.support.IntegrationTest;
import com.stockledger.support.TestFixtures.Owner;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class IdempotencyCleanupJobTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier("autoReorderJob") Job autoReorderJob;
    @Autowired @Qualifier("idempotencyCleanupJob") Job cleanupJob;

    private void insertKey(long storeId, String key, String age) {
        jdbc.update("""
                insert into idempotency_record(store_id, idem_key, request_hash, created_at)
                values (?, ?, repeat('0', 64), now() - ?::interval)
                """, storeId, key, age);
    }

    private boolean exists(long storeId, String key) {
        return jdbc.queryForObject("select count(*) from idempotency_record where store_id = ? and idem_key = ?",
                Integer.class, storeId, key) == 1;
    }

    @Test
    void 정리_잡은_24시간_지난_키만_삭제() throws Exception {
        Owner owner = signup(mvc);
        insertKey(owner.storeId(), "old", "25 hours");
        insertKey(owner.storeId(), "edge", "23 hours 59 minutes");
        insertKey(owner.storeId(), "new", "1 minute");

        var exec = jobLauncher.run(cleanupJob, BatchTestSupport.params(uniqueDate()));
        assertThat(exec.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(exec.getStepExecutions().iterator().next().getWriteCount()).isGreaterThanOrEqualTo(1);
        assertThat(exists(owner.storeId(), "old")).isFalse();
        assertThat(exists(owner.storeId(), "edge")).isTrue();
        assertThat(exists(owner.storeId(), "new")).isTrue();
    }

    @Test
    void 스케줄러는_이미_끝난_날짜를_다시_실행해도_예외없이_넘어간다() throws Exception {
        BatchScheduler scheduler = new BatchScheduler(jobLauncher, autoReorderJob, cleanupJob, cleanupJob, cleanupJob);
        LocalDate date = uniqueDate();
        assertThat(scheduler.launch(cleanupJob, date)).isEqualTo(BatchStatus.COMPLETED);
        assertThat(scheduler.launch(cleanupJob, date)).isNull();
    }
}
