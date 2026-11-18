package com.sharedledger.domain.transaction.imports.parser;

import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

/** 명세서 파일을 읽지 못함. 메시지에 파일 내용을 담지 않는다 */
public class ImportFileException extends BusinessException {

    public ImportFileException(ErrorCode errorCode) {
        super(errorCode);
    }
}
