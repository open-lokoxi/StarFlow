package com.starflow.application.result;

import java.util.List;
import java.util.Objects;

/**
 * 应用用例的统一返回结果。失败不是异常控制流，技术原因仍保留用于诊断。
 */
public sealed interface Result<T> permits Result.Success, Result.Failure {

    record Success<T>(T value) implements Result<T> {
        public Success {
            // Void 成功结果允许携带 null。
        }

        public static <T> Success<T> of(T value) {
            return new Success<>(value);
        }
    }

    record Failure<T>(
            ErrorCode code,
            String message,
            List<FieldError> fieldErrors,
            Integer sourceRow,
            String path,
            Throwable technicalCause) implements Result<T> {

        public Failure {
            Objects.requireNonNull(code, "code");
            message = requireMessage(message);
            fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
            if (fieldErrors.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("fieldErrors 不能包含 null。");
            }
            if (sourceRow != null && sourceRow < 1) {
                throw new IllegalArgumentException("sourceRow 必须为正数。");
            }
            if (path != null && path.isBlank()) {
                path = null;
            }
        }

        public static <T> Failure<T> of(ErrorCode code, String message) {
            return new Failure<>(code, message, List.of(), null, null, null);
        }

        public static <T> Failure<T> validation(String field, String message,
                                                 Throwable technicalCause) {
            return new Failure<>(ErrorCode.VALIDATION_ERROR, message,
                    List.of(new FieldError(field, message)), null, null, technicalCause);
        }

        private static String requireMessage(String value) {
            Objects.requireNonNull(value, "message");
            if (value.isBlank()) {
                throw new IllegalArgumentException("message 不能为空。");
            }
            return value;
        }
    }
}