package com.starflow.ui.component;

import org.junit.jupiter.api.Test;

import com.starflow.application.result.ErrorCode;

import static org.junit.jupiter.api.Assertions.assertFalse;

class ErrorMessageMapperTest {
    @Test
    void mapsEveryErrorCodeToNonEmptyChineseMessage() {
        for (ErrorCode code : ErrorCode.values()) {
            String message = ErrorMessageMapper.map(code);
            assertFalse(message.isBlank(), code.name());
        }
    }
}
