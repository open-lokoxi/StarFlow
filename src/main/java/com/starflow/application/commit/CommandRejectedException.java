package com.starflow.application.commit;

import java.util.List;
import java.util.Objects;

import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;

/** Internal precondition failure used inside a commit candidate factory. */
public final class CommandRejectedException extends RuntimeException {
    private final ErrorCode code;
    private final List<FieldError> fieldErrors;

    private CommandRejectedException(ErrorCode code, String message,
                                      List<FieldError> fieldErrors, Throwable cause) {
        super(message, cause);
        this.code = Objects.requireNonNull(code, "code");
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public static CommandRejectedException of(ErrorCode code, String message) {
        return new CommandRejectedException(code, message, List.of(), null);
    }

    public static CommandRejectedException field(ErrorCode code, String field, String message) {
        return new CommandRejectedException(code, message, List.of(new FieldError(field, message)), null);
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldError> fieldErrors() {
        return fieldErrors;
    }
}
