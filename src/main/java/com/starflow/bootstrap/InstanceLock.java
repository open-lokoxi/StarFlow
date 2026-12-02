package com.starflow.bootstrap;

import com.starflow.application.result.Result;

/** 数据目录单实例可写锁，必须先于任何账本访问获取。 */
public interface InstanceLock extends AutoCloseable {
    Result<Void> acquire();

    boolean isHeld();

    @Override
    void close();
}
