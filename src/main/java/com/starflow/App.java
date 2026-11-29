package com.starflow;

import com.starflow.application.commit.DataChangedListener;
import com.starflow.application.entry.EntryDraftService;
import com.starflow.bootstrap.AppClock;
import com.starflow.bootstrap.AppContext;
import com.starflow.bootstrap.AppPaths;
import com.starflow.bootstrap.StarFlowApplication;
import com.starflow.bootstrap.StartupException;
import com.starflow.infrastructure.persistence.JsonEntryDraftStore;
import com.starflow.ui.StarFlowWindow;
import com.starflow.ui.entry.EntryPresenter;
import com.starflow.ui.theme.ThemeManager;

import javax.swing.SwingUtilities;

public final class App {
    private App() {
    }

    public static void main(String[] args) {
        if (args.length == 1 && "--help".equals(args[0])) {
            System.out.println("StarFlow / 星记：Swing 导航骨架");
            System.out.println("用法：java -jar starflow-0.1.0-SNAPSHOT.jar [--data-dir=<绝对路径>]");
            System.out.println("默认目录：%LOCALAPPDATA%/StarFlow；启动时加载真实账本，明确保存的草稿单独写入 draft.json。");
            return;
        }

        AppPaths paths;
        try {
            paths = AppPaths.fromArguments(args);
        } catch (IllegalArgumentException exception) {
            System.err.println("启动参数错误：" + exception.getMessage());
            System.exit(2);
            return;
        }

        AppContext context;
        try {
            context = StarFlowApplication.start(paths, AppClock.systemDefault());
        } catch (StartupException exception) {
            System.err.println("账本启动失败[" + exception.code() + "]：" + exception.getMessage());
            System.exit(3);
            return;
        }
        AppContext appContext = context;
        SwingUtilities.invokeLater(() -> {
            ThemeManager.applySystemTheme();
            StarFlowWindow window = new StarFlowWindow(paths, appContext,
                    new EntryPresenter(appContext.billService()),
                    new EntryDraftService(new JsonEntryDraftStore(paths)),
                    appContext.metadataService(), appContext.metadataUsageService(),
                    appContext.billService());
            DataChangedListener dataChangedListener = window.dataChangedListener();
            window.setWindowDisposedAction(
                    () -> appContext.commitCoordinator().removeListener(dataChangedListener));
            appContext.commitCoordinator().addListener(dataChangedListener);
            window.show();
        });
    }
}
