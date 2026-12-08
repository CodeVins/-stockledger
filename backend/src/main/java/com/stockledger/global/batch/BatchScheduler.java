package com.stockledger.global.batch;

import com.stockledger.domain.purchase.PurchaseOrderService;
import java.time.LocalDate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** 매일 03:00 자동 발주, 03:30 멱등키 정리, 04:00 원장·잔액 정합성 검증, 매월 1일 02:00 월 마감(KST). batch.schedule.enabled=false면 등록되지 않는다(테스트). */
@Slf4j
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "batch.schedule.enabled", havingValue = "true")
public class BatchScheduler {

    private final JobLauncher jobLauncher;
    private final Job autoReorderJob;
    private final Job idempotencyCleanupJob;
    private final Job monthlyCloseJob;
    private final Job ledgerReconcileJob;

    public BatchScheduler(JobLauncher jobLauncher, @Qualifier("autoReorderJob") Job autoReorderJob,
                          @Qualifier("idempotencyCleanupJob") Job idempotencyCleanupJob,
                          @Qualifier("monthlyCloseJob") Job monthlyCloseJob,
                          @Qualifier("ledgerReconcileJob") Job ledgerReconcileJob) {
        this.jobLauncher = jobLauncher;
        this.autoReorderJob = autoReorderJob;
        this.idempotencyCleanupJob = idempotencyCleanupJob;
        this.monthlyCloseJob = monthlyCloseJob;
        this.ledgerReconcileJob = ledgerReconcileJob;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")
    public void autoReorder() {
        launch(autoReorderJob, LocalDate.now(PurchaseOrderService.KST));
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    public void idempotencyCleanup() {
        launch(idempotencyCleanupJob, LocalDate.now(PurchaseOrderService.KST));
    }

    /** runDate의 전월을 마감. 자정 직후 커밋된 전월 기록까지 들어오도록 02:00에 돈다. */
    @Scheduled(cron = "0 0 2 1 * *", zone = "Asia/Seoul")
    public void monthlyClose() {
        launch(monthlyCloseJob, LocalDate.now(PurchaseOrderService.KST));
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void ledgerReconcile() {
        launch(ledgerReconcileJob, LocalDate.now(PurchaseOrderService.KST));
    }

    /** 잡을 실행하고 최종 상태를 돌려준다. 같은 runDate가 이미 끝났으면 로그만 남기고 null. */
    BatchStatus launch(Job job, LocalDate runDate) {
        try {
            var params = new JobParametersBuilder().addLocalDate("runDate", runDate).toJobParameters();
            BatchStatus status = jobLauncher.run(job, params).getStatus();
            log.info("{} runDate={} 종료: {}", job.getName(), runDate, status);
            return status;
        } catch (JobInstanceAlreadyCompleteException e) {
            log.info("{} runDate={} 는 이미 완료되어 건너뜀", job.getName(), runDate);
            return null;
        } catch (Exception e) {
            log.error("{} runDate={} 실행 실패", job.getName(), runDate, e);
            return BatchStatus.FAILED;
        }
    }
}
