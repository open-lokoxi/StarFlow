package com.starflow.application.commit;

/**
 * 最小变更通知端口。监听器在提交线程同步执行，异常会被隔离并随成功结果返回。
 */
@FunctionalInterface
public interface DataChangedListener {
    void onDataChanged(DataChanged event) throws Exception;
}
