package com.starflow.application.commit;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.starflow.application.persistence.DataRepository;
import com.starflow.application.persistence.StorageException;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.FieldError;
import com.starflow.application.result.Result;
import com.starflow.domain.DomainValidationException;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Settings;

/**
 * 串行化一次完整业务提交：基于最新快照构建候选、保存、替换内存并通知。
 */
public final class CommitCoordinator {
    private static final String BUSY_MESSAGE = "另一项修改正在保存，请稍后重试。";
    private static final String SAVE_FAILED_MESSAGE = "账本保存失败，当前已提交数据未改变。";

    private final SnapshotStore snapshotStore;
    private final DataRepository repository;
    private final Clock clock;
    private final CopyOnWriteArrayList<DataChangedListener> listeners;
    private final Semaphore modificationGate = new Semaphore(1, true);

    public CommitCoordinator(SnapshotStore snapshotStore, DataRepository repository, Clock clock,
                             List<DataChangedListener> listeners) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.clock = Objects.requireNonNull(clock, "clock");
        List<DataChangedListener> initialListeners = List.copyOf(Objects.requireNonNull(listeners, "listeners"));
        if (initialListeners.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("listeners 不能包含 null。");
        }
        this.listeners = new CopyOnWriteArrayList<>(initialListeners);
    }

    /**
     * 注册一个变更监听器。同一实例重复注册不会重复通知。
     *
     * <p>监听器在提交线程同步调用；Swing 监听器必须自行切换到 EDT 更新界面。
     * 通知开始后新增的监听器从下一次提交开始接收事件。
     *
     * @return 本次是否新增了监听器
     */
    public boolean addListener(DataChangedListener listener) {
        return listeners.addIfAbsent(Objects.requireNonNull(listener, "listener"));
    }

    /**
     * 注销一个变更监听器。窗口关闭时必须调用，避免已销毁页面继续接收事件。
     *
     * @return 是否找到并移除了监听器
     */
    public boolean removeListener(DataChangedListener listener) {
        return listeners.remove(Objects.requireNonNull(listener, "listener"));
    }

    public Result<CommitSuccess> commit(Function<AppSnapshot, AppData> candidateFactory) {
        Objects.requireNonNull(candidateFactory, "candidateFactory");
        if (!modificationGate.tryAcquire()) {
            return Result.Failure.of(ErrorCode.BUSY, BUSY_MESSAGE);
        }
        try {
            return commitWhileLocked(candidateFactory);
        } finally {
            modificationGate.release();
        }
    }

    /**
     * 偏好更新函数在修改门禁内基于最新快照执行，避免旧设置覆盖同时提交的账单。
     */
    public Result<CommitSuccess> commitSettings(UnaryOperator<Settings> settingsUpdater) {
        Objects.requireNonNull(settingsUpdater, "settingsUpdater");
        return commit(snapshot -> {
            Settings updated = Objects.requireNonNull(settingsUpdater.apply(snapshot.data().settings()),
                    "settingsUpdater result");
            return withSettings(snapshot.data(), updated);
        });
    }

    private Result<CommitSuccess> commitWhileLocked(Function<AppSnapshot, AppData> candidateFactory) {
        AppSnapshot previous = snapshotStore.current();
        AppData candidate;
        try {
            candidate = candidateFactory.apply(previous);
        } catch (CommandRejectedException exception) {
            return new Result.Failure<>(exception.code(), exception.getMessage(),
                    exception.fieldErrors(), null, null, exception);
        } catch (DomainValidationException exception) {
            return validationFailure(exception);
        } catch (RuntimeException exception) {
            return failure(ErrorCode.INTERNAL_ERROR, "构建账本候选时发生内部错误。", exception);
        }
        if (candidate == null) {
            return validationFailure(new DomainValidationException("candidate", "候选账本不能为空。"));
        }

        AppData stampedCandidate = candidateWithSavedAt(candidate);
        AppSnapshot next;
        try {
            next = new AppSnapshot(previous.revision() + 1, stampedCandidate, clock);
        } catch (RuntimeException exception) {
            return validationFailure(exception);
        }

        try {
            DataRepository.SaveResult saveResult = repository.saveSnapshot(stampedCandidate);
            if (saveResult == null || !saveResult.committed()) {
                return failure(ErrorCode.STORAGE_WRITE_FAILED, SAVE_FAILED_MESSAGE, null);
            }
        } catch (StorageException exception) {
            if (wasCommittedDespiteFailure(stampedCandidate, exception)) {
                return installAndNotify(previous, next);
            }
            return storageFailure(exception);
        } catch (RuntimeException exception) {
            if (wasCommittedDespiteFailure(stampedCandidate)) {
                return installAndNotify(previous, next);
            }
            return failure(ErrorCode.STORAGE_WRITE_FAILED, SAVE_FAILED_MESSAGE, exception);
        }

        return installAndNotify(previous, next);
    }

    private Result<CommitSuccess> installAndNotify(AppSnapshot previous, AppSnapshot next) {
        DataChanged event = new DataChanged(previous.revision(), next.revision(), next);
        snapshotStore.installCommitted(next);
        List<NotificationFailure> failures = notifyListeners(event);
        return new Result.Success<>(new CommitSuccess(previous.revision(), next.revision(), next, failures));
    }

    private List<NotificationFailure> notifyListeners(DataChanged event) {
        List<DataChangedListener> notificationListeners = List.copyOf(listeners);
        List<NotificationFailure> failures = new ArrayList<>();
        for (int index = 0; index < notificationListeners.size(); index++) {
            try {
                notificationListeners.get(index).onDataChanged(event);
            } catch (VirtualMachineError error) {
                throw error;
            } catch (Exception exception) {
                failures.add(new NotificationFailure(index, exception));
            }
        }
        return List.copyOf(failures);
    }

    private AppData candidateWithSavedAt(AppData candidate) {
        LocalDateTime savedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        return new AppData(candidate.schemaVersion(), savedAt, candidate.bills(), candidate.categories(),
                candidate.tags(), candidate.importBatches(), candidate.settings());
    }

    private boolean wasCommittedDespiteFailure(AppData candidate, StorageException exception) {
        return exception.failure() == StorageException.StorageFailure.WRITE_FAILED
                && wasCommittedDespiteFailure(candidate);
    }

    private boolean wasCommittedDespiteFailure(AppData candidate) {
        try {
            DataRepository.LoadResult loadResult = repository.load();
            return loadResult.data() != null && candidate.equals(loadResult.data());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private Result<CommitSuccess> storageFailure(StorageException exception) {
        return switch (exception.failure()) {
            case INVALID_DATA -> validationFailure(exception);
            case READ_FAILED, RECOVERY_NOT_AVAILABLE -> failure(ErrorCode.STORAGE_READ_FAILED,
                    "读取账本失败，请检查数据目录后重试。", exception);
            case WRITE_FAILED -> failure(ErrorCode.STORAGE_WRITE_FAILED, SAVE_FAILED_MESSAGE, exception);
            case UNSUPPORTED_VERSION -> failure(ErrorCode.UNSUPPORTED_VERSION,
                    "账本结构版本高于当前程序支持版本。", exception);
        };
    }

    private Result<CommitSuccess> validationFailure(RuntimeException exception) {
        DomainValidationException validation = exception instanceof DomainValidationException domain
                ? domain
                : new DomainValidationException("candidate", "候选账本校验失败。", exception);
        String message = validation.getMessage() == null ? "候选账本校验失败。" : validation.getMessage();
        return new Result.Failure<>(ErrorCode.VALIDATION_ERROR, message,
                List.of(new FieldError(validation.field(), message)), null, null, exception);
    }

    private static <T> Result.Failure<T> failure(ErrorCode code, String message, Throwable cause) {
        return new Result.Failure<>(code, message, List.of(), null, null, cause);
    }

    private static AppData withSettings(AppData data, Settings settings) {
        return new AppData(data.schemaVersion(), data.savedAt(), data.bills(), data.categories(),
                data.tags(), data.importBatches(), settings);
    }
}
