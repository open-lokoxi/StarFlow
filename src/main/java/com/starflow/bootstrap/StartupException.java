package com.starflow.bootstrap;

import java.util.Objects;

import com.starflow.application.result.ErrorCode;

/** Startup failure that must stop the application before GUI construction. */
public final class StartupException extends RuntimeException {
    private final ErrorCode code;

    public StartupException(ErrorCode code, String message) {
        this(code, message, null);
    }

    public StartupException(ErrorCode code, String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
        this.code = Objects.requireNonNull(code, "code");
    }

    public ErrorCode code() {
        return code;
    }
}
