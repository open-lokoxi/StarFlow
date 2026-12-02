package com.starflow.bootstrap;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileChannelInstanceLockTest {
    @TempDir
    Path directory;

    @Test
    void secondLockForSameDirectoryIsRejectedUntilFirstCloses() {
        AppPaths paths = new AppPaths(directory);
        FileChannelInstanceLock first = new FileChannelInstanceLock(paths);
        FileChannelInstanceLock second = new FileChannelInstanceLock(paths);

        assertInstanceOf(Result.Success.class, first.acquire());
        Result<Void> rejected = second.acquire();
        Result.Failure<Void> failure = assertInstanceOf(Result.Failure.class, rejected);
        assertEquals(ErrorCode.INSTANCE_LOCKED, failure.code());
        assertTrue(first.isHeld());
        assertFalse(second.isHeld());

        first.close();
        assertFalse(first.isHeld());
        assertInstanceOf(Result.Success.class, second.acquire());
        second.close();
    }
}
