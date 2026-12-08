package com.stockledger.domain.report;

import com.stockledger.domain.report.dto.MonthlyStockRow;
import com.stockledger.global.security.LoginMember;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 월별 수불부(수량). 세무 자료라 OWNER·MANAGER만. */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('OWNER','MANAGER')")
public class ReportController {

    private static final MediaType TEXT_CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final MonthlyStockReportService reportService;

    @GetMapping("/monthly-stock")
    public List<MonthlyStockRow> monthlyStock(@AuthenticationPrincipal LoginMember me, @RequestParam String month,
                                              @RequestParam(required = false) Long warehouseId) {
        return reportService.report(me.storeId(), reportService.parseMonth(month), warehouseId);
    }

    /** 같은 내용의 CSV. 파일명 수불부_yyyy-MM.csv(RFC 5987). */
    @GetMapping("/monthly-stock.csv")
    public ResponseEntity<byte[]> monthlyStockCsv(@AuthenticationPrincipal LoginMember me,
                                                  @RequestParam String month,
                                                  @RequestParam(required = false) Long warehouseId) {
        YearMonth m = reportService.parseMonth(month);
        byte[] body = MonthlyStockCsv.toCsv(reportService.report(me.storeId(), m, warehouseId));
        return ResponseEntity.ok()
                .contentType(TEXT_CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("수불부_" + m + ".csv", StandardCharsets.UTF_8).build().toString())
                .body(body);
    }
}
