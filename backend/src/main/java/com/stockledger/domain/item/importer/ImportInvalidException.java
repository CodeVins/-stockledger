package com.stockledger.domain.item.importer;

import com.stockledger.domain.item.importer.dto.ImportPreview;
import com.stockledger.global.exception.BusinessException;
import com.stockledger.global.exception.ErrorCode;
import lombok.Getter;

/** 등록 시 다시 검증했더니 오류 줄이 있음. 응답 본문에 미리보기를 함께 싣는다(400 {code,message,preview}). */
@Getter
public class ImportInvalidException extends BusinessException {

    private final ImportPreview preview;

    public ImportInvalidException(ImportPreview preview) {
        super(ErrorCode.IMPORT_INVALID);
        this.preview = preview;
    }
}
