package com.starflow;

import java.time.Duration;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.bootstrap.AppClock;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.bootstrap.DefaultStartupRecoveryService;
import com.starflow.bootstrap.InstanceLock;
import com.starflow.bootstrap.StartupDiagnosis;
import com.starflow.bootstrap.StartupException;
import com.starflow.infrastructure.persistence.JsonEntryDraftStore;
import com.starflow.ui.StarFlowWindow;
import com.starflow.ui.entry.EntryPresenter;
import com.starflow.ui.theme.ThemeManager;

public final class App {
    private App() {
    }

    public static void main(String[] args) {
        if ("headless-check".equals(System.getProperty("starflow.lifecycleMode"))) {
            int code = launchLifecycleCheck(args);
            if (code != 0) {
                System.exit(code);
            }
            return;
        }
        int exitCode = launch(args, new GuiStartupPrompter());
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /** 进程级冒烟入口：只诊断并立即释放锁，不创建 Swing 窗口。 */
    static int launchLifecycleCheck(String[] args) {
        AppPaths paths;
        try {
            paths = AppPaths.fromArguments(args);
        } catch (IllegalArgumentException exception) {
            return 2;
        }
        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(AppClock.systemDefault());
        StartupDiagnosis diagnosis;
        try {
            diagnosis = recovery.diagnoseAndBoot(paths);
        } catch (StartupException exception) {
            System.err.println(exception.code() + ": " + exception.getMessage());
            return 3;
        }
        try {
            return switch (diagnosis) {
                case StartupDiagnosis.Ready ready -> {
                    String hold = System.getProperty("starflow.lifecycleHoldMillis", "0");
                    long millis = Long.parseLong(hold);
                    if (millis > 0) {
                        try {
                            Thread.sleep(millis);
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    yield 0;
                }
                case StartupDiagnosis.InstanceLocked locked -> {
                    System.err.println("INSTANCE_LOCKED: " + locked.lockFile().getParent());
                    yield 4;
                }
                case StartupDiagnosis.BackupRecoverable recoverable -> {
                    System.err.println("BACKUP_RECOVERABLE: " + recoverable.backupSavedAt());
                    yield 5;
                }
                case StartupDiagnosis.CorruptedUnrecoverable corrupted -> {
                    System.err.println("CORRUPTED_UNRECOVERABLE: " + corrupted.reason());
                    yield 6;
                }
                case StartupDiagnosis.UnsupportedVersion version -> {
                    System.err.println("UNSUPPORTED_VERSION: " + version.foundVersion());
                    yield 7;
                }
            };
        } finally {
            recovery.abortAndReleaseLock();
        }
    }

    /** 可注入提示器入口；正常 GUI 使用 GuiStartupPrompter，自动化可验证退出码。 */
    static int launch(String[] args, StartupPrompter prompter) {
        if (args.length == 1 && "--help".equals(args[0])) {
            System.out.println("StarFlow / 星记：Windows 本地记账应用");
            System.out.println("用法：java -jar starflow-0.1.0-SNAPSHOT.jar [--data-dir=<绝对路径>]");
            System.out.println("默认目录：%LOCALAPPDATA%/StarFlow；启动先获取 app.lock，再加载真实账本。");
            return 0;
        }

        AppPaths paths;
        try {
            paths = AppPaths.fromArguments(args);
        } catch (IllegalArgumentException exception) {
            System.err.println("启动参数错误：" + exception.getMessage());
            return 2;
        }

        DefaultStartupRecoveryService recovery = new DefaultStartupRecoveryService(
                AppClock.systemDefault());
        StartupDiagnosis diagnosis;
        try {
            diagnosis = recovery.diagnoseAndBoot(paths);
        } catch (StartupException exception) {
            prompter.fatal(paths, exception);
            return 3;
        }

        switch (diagnosis) {
            case StartupDiagnosis.Ready ready -> {
                SwingUtilities.invokeLater(() -> launchWindow(paths, ready.context()));
                return 0;
            }
            case StartupDiagnosis.BackupRecoverable recoverable -> {
                return prompter.confirmBackup(recoverable)
                        ? recover(paths, recovery) : abort(recovery);
            }
            case StartupDiagnosis.CorruptedUnrecoverable corrupted -> {
                return prompter.confirmFresh(corrupted) ? recoverFresh(paths, recovery) : abort(recovery);
            }
            case StartupDiagnosis.UnsupportedVersion version -> {
                prompter.unsupported(version);
                recovery.abortAndReleaseLock();
                return 3;
            }
            case StartupDiagnosis.InstanceLocked locked -> {
                prompter.locked(locked);
                return 4;
            }
        }
    }

    static int recover(AppPaths paths, DefaultStartupRecoveryService recovery) {
        var result = recovery.recoverFromBackup(paths);
        if (result instanceof com.starflow.application.result.Result.Success<AppContext> success) {
            launchWindow(paths, success.value());
            return 0;
        }
        recovery.abortAndReleaseLock();
        return 3;
    }

    private static int abort(DefaultStartupRecoveryService recovery) {
        recovery.abortAndReleaseLock();
        return 3;
    }

    static int recoverFresh(AppPaths paths, DefaultStartupRecoveryService recovery) {
        var result = recovery.archiveAndInitializeFresh(paths);
        if (result instanceof com.starflow.application.result.Result.Success<AppContext> success) {
            launchWindow(paths, success.value());
            return 0;
        }
        recovery.abortAndReleaseLock();
        return 3;
    }

    static void launchWindow(AppPaths paths, AppContext context) {
        SwingUtilities.invokeLater(() -> {
            ThemeManager.applySystemTheme();
            StarFlowWindow window = new StarFlowWindow(paths, context,
                    new EntryPresenter(context.billService()),
                    new EntryDraftService(new JsonEntryDraftStore(paths)),
                    context.metadataService(), context.metadataUsageService(),
                    context.billService());
            DataChangedListener listener = window.dataChangedListener();
            window.setWindowDisposedAction(() -> shutdown(context, listener));
            context.commitCoordinator().addListener(listener);
            window.show();
        });
    }

    private static void shutdown(AppContext context, DataChangedListener listener) {
        context.commitCoordinator().removeListener(listener);
        boolean writesFinished = context.backgroundTaskExecutor()
                .awaitWritesAndShutdown(Duration.ofSeconds(10));
        if (!writesFinished) {
            System.err.println("退出时仍有后台写入未完成，已保留锁与现场。");
        }
        InstanceLock lock = context.instanceLock();
        if (lock != null) {
            lock.close();
        }
    }

    interface StartupPrompter {
        boolean confirmBackup(StartupDiagnosis.BackupRecoverable recoverable);
        boolean confirmFresh(StartupDiagnosis.CorruptedUnrecoverable corrupted);
        void unsupported(StartupDiagnosis.UnsupportedVersion version);
        void locked(StartupDiagnosis.InstanceLocked locked);
        void fatal(AppPaths paths, StartupException exception);
    }

    private static final class GuiStartupPrompter implements StartupPrompter {
        @Override
        public boolean confirmBackup(StartupDiagnosis.BackupRecoverable recoverable) {
            String message = "主账本无法读取。备份时间：" + recoverable.backupSavedAt()
                    + "\n恢复后可能缺失最近修改。是否归档损坏主文件并恢复备份？";
            return JOptionPane.showConfirmDialog(null, message, "恢复账本备份",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
        }

        @Override
        public boolean confirmFresh(StartupDiagnosis.CorruptedUnrecoverable corrupted) {
            int choice = JOptionPane.showOptionDialog(null,
                    corrupted.reason() + "\n数据目录：" + corrupted.dataDir()
                            + "\n可退出保留现场，或归档现场后新建空白账本。",
                    "账本损坏", JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null,
                    new Object[]{"退出", "归档并新建空白账本"}, "退出");
            return choice == 1;
        }

        @Override
        public void unsupported(StartupDiagnosis.UnsupportedVersion version) {
            JOptionPane.showMessageDialog(null,
                    "账本版本 " + version.foundVersion() + " 高于当前支持版本 "
                            + version.supportedVersion() + "，已拒绝可写加载。",
                    "账本版本不兼容", JOptionPane.ERROR_MESSAGE);
        }

        @Override
        public void locked(StartupDiagnosis.InstanceLocked locked) {
            JOptionPane.showMessageDialog(null,
                    "该数据目录正被另一个星记实例使用：\n" + locked.lockFile().getParent(),
                    "实例已锁定", JOptionPane.WARNING_MESSAGE);
        }

        @Override
        public void fatal(AppPaths paths, StartupException exception) {
            JOptionPane.showMessageDialog(null,
                    "账本启动失败[" + exception.code() + "]：" + exception.getMessage()
                            + "\n数据目录：" + paths.dataDirectory(),
                    "启动失败", JOptionPane.ERROR_MESSAGE);
        }
    }
}
