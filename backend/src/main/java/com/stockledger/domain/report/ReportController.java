package com.stockledger.domain.report;

import com.stockledger.domain.report.dto.MonthlyStockRow;
import com.stockledger.global.security.LoginMember;
import java.util.List;
import lombok.RequiredArgsConstructor;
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

    private final MonthlyStockReportService reportService;

    @GetMapping("/monthly-stock")
    public List<MonthlyStockRow> monthlyStock(@AuthenticationPrincipal LoginMember me, @RequestParam String month,
                                              @RequestParam(required = false) Long warehouseId) {
        return reportService.report(me.storeId(), reportService.parseMonth(month), warehouseId);
    }
}
