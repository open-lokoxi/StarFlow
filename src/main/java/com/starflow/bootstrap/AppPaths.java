package com.starflow.bootstrap;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

public record AppPaths(Path dataDirectory) {
    public AppPaths {
        Objects.requireNonNull(dataDirectory, "dataDirectory");
        if (!dataDirectory.isAbsolute()) {
            throw new IllegalArgumentException("数据目录必须为绝对路径，不能依赖启动工作目录。");
        }
        dataDirectory = dataDirectory.normalize();
    }

    public static AppPaths fromArguments(String[] arguments) {
        return fromArguments(arguments, System.getenv());
    }

    static AppPaths fromArguments(String[] arguments, Map<String, String> environment) {
        Objects.requireNonNull(arguments, "arguments");
        Objects.requireNonNull(environment, "environment");

        if (arguments.length == 0) {
            String localAppData = environment.get("LOCALAPPDATA");
            if (localAppData == null || localAppData.isBlank()) {
                throw new IllegalArgumentException("未找到 LOCALAPPDATA，请通过 --data-dir=<绝对路径> 指定数据目录。");
            }
            return new AppPaths(Path.of(localAppData).resolve("StarFlow"));
        }

        if (arguments.length != 1 || arguments[0] == null
                || !arguments[0].startsWith("--data-dir=")) {
            throw new IllegalArgumentException("仅支持 --data-dir=<绝对路径>；使用 --help 查看帮助。");
        }

        String override = arguments[0].substring("--data-dir=".length());
        if (override.isBlank()) {
            throw new IllegalArgumentException("--data-dir 不能为空。");
        }
        return new AppPaths(Path.of(override));
    }

    public Path dataFile() {
        return dataDirectory.resolve("data.json");
    }

    public Path backupFile() {
        return dataDirectory.resolve("data.json.bak");
    }

    public Path lockFile() {
        return dataDirectory.resolve("app.lock");
    }

    public Path uiPreferencesFile() {
        return dataDirectory.resolve("ui-preferences.json");
    }
    public Path draftFile() {
        return dataDirectory.resolve("draft.json");
    }

    public Path mainTempFile() {
        return dataDirectory.resolve("data.json.tmp");
    }

    public Path backupTempFile() {
        return dataDirectory.resolve("data.json.bak.tmp");
    }

    public Path recoveryDirectory() {
        return dataDirectory.resolve("recovery");
    }
}
