package com.starflow.bootstrap;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;

/** 基于 app.lock 的真实文件锁；锁文件存在不代表占用，仅 tryLock 结果有效。 */
public final class FileChannelInstanceLock implements InstanceLock {
    private final AppPaths paths;
    private final AtomicBoolean held = new AtomicBoolean();
    private FileChannel channel;
    private FileLock lock;

    public FileChannelInstanceLock(AppPaths paths) {
        this.paths = Objects.requireNonNull(paths, "paths");
    }

    @Override
    public Result<Void> acquire() {
        if (held.get()) {
            return new Result.Success<>(null);
        }
        Path file = paths.lockFile();
        try {
            Files.createDirectories(paths.dataDirectory());
            channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = channel.tryLock();
            if (lock == null) {
                closeChannel();
                return Result.Failure.of(ErrorCode.INSTANCE_LOCKED,
                        "该数据目录正被另一个星记实例使用：" + paths.dataDirectory());
            }
            held.set(true);
            return new Result.Success<>(null);
        } catch (OverlappingFileLockException exception) {
            closeChannel();
            return Result.Failure.of(ErrorCode.INSTANCE_LOCKED,
                    "该数据目录已在当前进程中锁定：" + paths.dataDirectory());
        } catch (IOException | SecurityException exception) {
            closeChannel();
            return new Result.Failure<>(ErrorCode.STORAGE_WRITE_FAILED,
                    "无法获取数据目录锁：" + paths.dataDirectory(),
                    java.util.List.of(), null, null, exception);
        }
    }

    @Override
    public boolean isHeld() {
        return held.get() && lock != null && lock.isValid();
    }

    @Override
    public void close() {
        held.set(false);
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
        } catch (IOException ignored) {
            // 释放失败仍需关闭通道；进程退出会由操作系统回收锁。
        } finally {
            lock = null;
            closeChannel();
        }
    }

    private void closeChannel() {
        try {
            if (channel != null) {
                channel.close();
            }
        } catch (IOException ignored) {
            // 关闭失败不影响锁冲突诊断。
        } finally {
            channel = null;
        }
    }
}
