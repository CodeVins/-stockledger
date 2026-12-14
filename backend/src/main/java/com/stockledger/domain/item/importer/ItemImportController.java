package com.stockledger.domain.item.importer;

import com.stockledger.domain.item.importer.dto.ImportPreview;
import com.stockledger.global.security.LoginMember;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 품목 CSV 일괄 등록(OWNER·MANAGER). 미리보기는 저장 없음, 등록은 Idempotency-Key 필수. */
@RestController
@RequestMapping("/api/items/import")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('OWNER','MANAGER')")
public class ItemImportController {

    private final ItemImportService importService;

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportPreview preview(@AuthenticationPrincipal LoginMember me, @RequestParam("file") MultipartFile file,
                                 @RequestParam(required = false) Long warehouseId) throws IOException {
        return importService.preview(me.storeId(), file.getBytes(), warehouseId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportPreview importItems(@AuthenticationPrincipal LoginMember me,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestParam("file") MultipartFile file,
                                     @RequestParam(required = false) Long warehouseId) throws IOException {
        return importService.importItems(me, key, file.getBytes(), warehouseId);
    }
}
