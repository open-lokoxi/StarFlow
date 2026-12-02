package com.starflow.ui.importing;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import com.starflow.application.importing.AiCategoryAdvisor;
import com.starflow.application.importing.ImportBatchDecisionCommand;
import com.starflow.application.importing.ImportBatchDecisionType;
import com.starflow.application.importing.ImportColumnMapping;
import com.starflow.application.importing.ImportCommitCommand;
import com.starflow.application.importing.ImportDecisionState;
import com.starflow.application.importing.ImportResult;
import com.starflow.application.importing.ImportRowDraft;
import com.starflow.application.importing.ImportRowEditCommand;
import com.starflow.application.importing.ImportService;
import com.starflow.application.importing.ImportSession;
import com.starflow.application.importing.ImportSessionSummary;
import com.starflow.application.importing.ParsedCsvPreview;
import com.starflow.application.preferences.UiPreferences;
import com.starflow.application.preferences.UiPreferencesStore;
import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.ErrorCode;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.ImportBatch;
import com.starflow.domain.validation.Money;
import com.starflow.ui.component.ErrorMessageMapper;
import com.starflow.ui.theme.UiTokens;

/** CSV 导入的四阶段 Swing 页面；业务校验、去重、分类与汇总全部委托 ImportService。 */
public final class ImportView extends JPanel {
    public enum Stage { SELECT_FILE, CONFIRM_MAPPING, PREVIEW_ROWS, RESULT }

    @FunctionalInterface
    public interface PreferenceSaver {
        Result<Void> save(UiPreferences preferences);
    }

    private static final String[] STEP_LABELS = {
            "1 选择文件", "2 确认导入信息", "3 逐行预览与处理", "4 提交结果"
    };
    private static final List<BillSource> IMPORT_SOURCES = List.of(
            BillSource.WECHAT, BillSource.ALIPAY, BillSource.OTHER);
    private static final Pattern DATE_OR_TIME = Pattern.compile(
            "\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}(?:\\s+\\d{1,2}:\\d{2}(?::\\d{2})?)?|\\d{1,2}:\\d{2}(?::\\d{2})?");
    private static final Pattern MONEY_TEXT = Pattern.compile("[¥￥]?[-+]?\\d[\\d,]*(?:\\.\\d{1,2})?");
    private static final Set<String> TYPE_WORDS = Set.of("收入", "支出", "收", "支", "不计收支", "中性交易");

    private final Supplier<AppSnapshot> snapshotSource;
    private final ImportService importService;
    private final Supplier<UiPreferences> preferencesSource;
    private final PreferenceSaver preferenceSaver;
    private final ExecutorService executor;

    private final CardLayout stageLayout = new CardLayout();
    private final JPanel stageCards = new JPanel(stageLayout);
    private final List<JLabel> stepLabels = new ArrayList<>();
    private final Map<String, MappingField> mappingFields = new LinkedHashMap<>();

    private final JComboBox<BillSource> platformCombo = new JComboBox<>(IMPORT_SOURCES.toArray(BillSource[]::new));
    private final JPanel uploadPanel = new JPanel(new BorderLayout(0, 12));
    private final JPanel fileCard = new JPanel(new GridBagLayout());
    private final JButton chooseFileButton = new JButton("选择 CSV 文件");
    private final JButton removeFileButton = new JButton("移除");
    private final JButton continueFileButton = new JButton("继续");
    private final JLabel fileNameLabel = new JLabel("尚未选择文件");
    private final JLabel fileSizeLabel = new JLabel(" ");
    private final JLabel fileSourceLabel = new JLabel(" ");
    private final JLabel fileErrorLabel = new JLabel(" ");
    private final JLabel dropTitleLabel = new JLabel("拖入 CSV 文件，或从本地选择", SwingConstants.CENTER);
    private final JLabel dropHintLabel = new JLabel("文件只在本地读取，不会上传网络", SwingConstants.CENTER);
    private final JPanel chooseFileRow = new JPanel(new FlowLayout(FlowLayout.CENTER));

    private final JLabel mappingErrorLabel = new JLabel(" ");
    private final JTextArea sampleArea = new JTextArea(8, 40);
    private final JToggleButton aiToggle = new JToggleButton("AI 增强导入");
    private final JLabel aiPreferenceState = new JLabel("关闭");
    private final JButton previousToFileButton = new JButton("上一步");
    private final JButton generatePreviewButton = new JButton("生成预览");
    private final JButton reidentifyButton = new JButton("重新识别文件");

    private final RowsTableModel rowsModel = new RowsTableModel();
    private final JTable rowsTable = new JTable(rowsModel);
    private final JScrollPane rowsScroll = new JScrollPane(rowsTable);
    private final JLabel summaryLabel = new JLabel(" ");
    private final JLabel commitBlockLabel = new JLabel(" ");
    private final JLabel aiFallbackLabel = new JLabel(" ");
    private final JLabel previewErrorLabel = new JLabel(" ");
    private final JButton repreviewButton = new JButton("重新生成预览");
    private final JTextField editorDate = new JTextField(12);
    private final JComboBox<BillType> editorType = new JComboBox<>(BillType.values());
    private final JTextField editorAmount = new JTextField(10);
    private final JTextField editorPurpose = new JTextField(18);
    private final JComboBox<Category> editorCategory = new JComboBox<>();
    private final JLabel editorSelection = new JLabel("未选择行");
    private final JTextArea editorDetails = new JTextArea(4, 36);
    private final JButton applyRowEditButton = new JButton("应用行修改");
    private final JComboBox<Category> batchCategory = new JComboBox<>();
    private final JButton useFileButton = new JButton("采用文件分类");
    private final JButton useAiButton = new JButton("采用 AI 分类");
    private final JButton assignCategoryButton = new JButton("指定分类");
    private final JButton useDefaultButton = new JButton("使用默认分类");
    private final JButton skipInvalidButton = new JButton("跳过无效行");
    private final JButton previousToMappingButton = new JButton("上一步");
    private final JButton commitButton = new JButton("提交导入");

    private final JLabel successfulRowsLabel = new JLabel(" ");
    private final JLabel duplicateSkippedLabel = new JLabel(" ");
    private final JLabel invalidSkippedLabel = new JLabel(" ");
    private final JLabel retainedDuplicateLabel = new JLabel(" ");
    private final JLabel totalSkippedLabel = new JLabel(" ");
    private final JLabel countEquationLabel = new JLabel(" ");
    private final JButton viewBatchButton = new JButton("查看导入批次");
    private final JButton continueImportButton = new JButton("继续导入");
    private final JButton returnToBillsButton = new JButton("返回账单详细");

    private final JLabel operationStatus = new JLabel(" ");
    private final JButton cancelButton = new JButton("取消导入");
    private final JLabel busyLabel = new JLabel(" ");

    private Stage stage = Stage.SELECT_FILE;
    private Path selectedFile;
    private long selectedFileSize = -1L;
    private ParsedCsvPreview parsed;
    private ImportSession session;
    private ImportResult result;
    private String editingRowId;
    private boolean busy;
    private boolean commitInProgress;
    private boolean commitRequiresRepreview;
    private boolean updatingMapping;
    private boolean updatingEditor;
    private boolean updatingAiToggle;
    private boolean disposed;
    private Runnable operationFinished = () -> { };
    private BiConsumer<UUID, LocalDate> viewBatchAction = (batchId, latestDate) -> { };
    private Runnable returnToBillsAction = () -> { };

    public ImportView(Supplier<AppSnapshot> snapshotSource, ImportService importService,
                      AiCategoryAdvisor aiAdvisor, UiPreferencesStore preferencesStore) {
        this(snapshotSource, importService, aiAdvisor, preferencesStore::load,
                preferencesStore::save, defaultExecutor());
    }

    public ImportView(Supplier<AppSnapshot> snapshotSource, ImportService importService,
                      AiCategoryAdvisor aiAdvisor, Supplier<UiPreferences> preferencesSource,
                      PreferenceSaver preferenceSaver) {
        this(snapshotSource, importService, aiAdvisor, preferencesSource, preferenceSaver,
                defaultExecutor());
    }

    ImportView(Supplier<AppSnapshot> snapshotSource, ImportService importService,
               AiCategoryAdvisor aiAdvisor, Supplier<UiPreferences> preferencesSource,
               PreferenceSaver preferenceSaver, ExecutorService executor) {
        super(new BorderLayout(0, 12));
        requireEventDispatchThread();
        this.snapshotSource = Objects.requireNonNull(snapshotSource, "snapshotSource");
        this.importService = Objects.requireNonNull(importService, "importService");
        Objects.requireNonNull(aiAdvisor, "aiAdvisor");
        this.preferencesSource = Objects.requireNonNull(preferencesSource, "preferencesSource");
        this.preferenceSaver = Objects.requireNonNull(preferenceSaver, "preferenceSaver");
        this.executor = Objects.requireNonNull(executor, "executor");
        setBorder(BorderFactory.createEmptyBorder(20, 24, 16, 24));
        setBackground(UiTokens.APP_BG);

        platformCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof BillSource source) {
                    setText(sourceLabel(source));
                }
                return this;
            }
        });
        styleImportButtons();

        add(header(), BorderLayout.NORTH);
        stageCards.setOpaque(false);
        stageCards.add(selectFileCard(), Stage.SELECT_FILE.name());
        stageCards.add(mappingCard(), Stage.CONFIRM_MAPPING.name());
        stageCards.add(previewCard(), Stage.PREVIEW_ROWS.name());
        stageCards.add(resultCard(), Stage.RESULT.name());
        add(stageCards, BorderLayout.CENTER);
        add(footer(), BorderLayout.SOUTH);

        platformCombo.setSelectedItem(BillSource.WECHAT);
        aiToggle.setSelected(preferencesSource.get().importAiEnabled());
        wireActions();
        renderStage();
        renderAiToggle();
        renderFileCard();
    }

    public boolean hasPendingWrite() {
        return commitInProgress;
    }

    public void setOperationFinishedAction(Runnable action) {
        operationFinished = Objects.requireNonNull(action, "action");
    }

    public void setViewBatchAction(BiConsumer<UUID, LocalDate> action) {
        viewBatchAction = Objects.requireNonNull(action, "action");
    }

    public void setReturnToBillsAction(Runnable action) {
        returnToBillsAction = Objects.requireNonNull(action, "action");
    }

    /** 离开导入页后再次进入时清空临时导入内容；提交中绝不重置。 */
    public void prepareForDisplay() {
        requireEventDispatchThread();
        if (busy) {
            return;
        }
        if (stage != Stage.SELECT_FILE || selectedFile != null || parsed != null || session != null) {
            resetToSelectFile();
        }
    }

    /** 账本 revision 变化时只提示复核，不丢弃用户正在处理的 session。 */
    public void snapshotChanged() {
        requireEventDispatchThread();
        if (stage == Stage.PREVIEW_ROWS && session != null) {
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.WARNING);
            previewErrorLabel.setText("账本已更新；提交时将复核预览是否过期。");
        }
    }

    public void dispose() {
        disposed = true;
        executor.shutdownNow();
    }

    public boolean selectFile(Path path) {
        requireEventDispatchThread();
        if (busy || path == null) {
            return false;
        }
        Path absolute = path.toAbsolutePath().normalize();
        String name = absolute.getFileName() == null ? absolute.toString() : absolute.getFileName().toString();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xls") || lower.endsWith(".xlsx")) {
            setFileError("暂不支持 Excel，请导出为 CSV 后重试。");
            return false;
        }
        if (!lower.endsWith(".csv")) {
            setFileError("暂不支持该文件格式，请选择 CSV 文件。");
            return false;
        }
        if (!Files.isRegularFile(absolute)) {
            setFileError("所选文件不存在或不可读取，请重新选择。");
            return false;
        }
        selectedFile = absolute;
        try {
            selectedFileSize = Files.size(absolute);
        } catch (RuntimeException | java.io.IOException exception) {
            selectedFileSize = -1L;
        }
        fileErrorLabel.setVisible(false);
        operationStatus.setText("已选择文件；请确认来源平台后继续。");
        renderFileCard();
        return true;
    }

    public void continueToMapping() {
        requireEventDispatchThread();
        if (busy || selectedFile == null) {
            return;
        }
        BillSource platform = selectedPlatform();
        setFileError(" ");
        runOperation(() -> importService.inspectFile(selectedFile, platform), inspected -> {
            if (inspected instanceof Result.Failure<ParsedCsvPreview> failure) {
                setFileError(failureText(failure));
                return;
            }
            parsed = ((Result.Success<ParsedCsvPreview>) inspected).value();
            populateMappingFields(parsed);
            mappingErrorLabel.setVisible(false);
            operationStatus.setText("已识别 " + parsed.totalDataRows() + " 行数据，请确认必填列。");
            setStage(Stage.CONFIRM_MAPPING);
        }, error -> setFileError("读取 CSV 失败：" + exceptionText(error)), false);
    }

    public void generatePreview() {
        requireEventDispatchThread();
        if (busy || parsed == null) {
            return;
        }
        ImportColumnMapping mapping = confirmedMapping();
        if (!mapping.hasAllRequiredColumns()) {
            mappingErrorLabel.setForeground(UiTokens.WARNING);
            mappingErrorLabel.setText("日期、金额和收支类型列必须确认后才能生成预览。");
            mappingErrorLabel.setVisible(true);
            return;
        }
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot == null) {
            mappingErrorLabel.setForeground(UiTokens.ERROR);
            mappingErrorLabel.setText("当前账本不可用，无法生成预览。");
            mappingErrorLabel.setVisible(true);
            return;
        }
        boolean aiEnabled = aiToggle.isSelected();
        ParsedCsvPreview capturedParsed = parsed;
        mappingErrorLabel.setVisible(false);
        runOperation(() -> importService.buildPreview(snapshot, capturedParsed, mapping, aiEnabled), built -> {
            if (built instanceof Result.Failure<ImportSession> failure) {
                showBuildFailure(failure);
                return;
            }
            session = ((Result.Success<ImportSession>) built).value();
            commitRequiresRepreview = false;
            previewErrorLabel.setVisible(false);
            repreviewButton.setVisible(false);
            setStage(Stage.PREVIEW_ROWS);
            renderPreview(List.of(), 0);
            operationStatus.setText(session.aiRequested() && !session.aiEffective()
                    ? "AI 不可用，已按普通导入生成预览。" : "预览已生成，请处理待确认项后提交。");
        }, error -> {
            mappingErrorLabel.setForeground(UiTokens.ERROR);
            mappingErrorLabel.setText("生成预览失败：" + exceptionText(error));
            mappingErrorLabel.setVisible(true);
        }, false);
    }

    public void commitImport() {
        requireEventDispatchThread();
        if (busy || session == null || !session.summary().canCommit() || commitRequiresRepreview) {
            return;
        }
        ImportCommitCommand command = new ImportCommitCommand(session.sessionId(),
                session.baseRevision(), session.fileInfo(), session.rows());
        ImportSession committingSession = session;
        previewErrorLabel.setVisible(false);
        repreviewButton.setVisible(false);
        runOperation(() -> importService.commit(command), committed -> {
            if (committed instanceof Result.Failure<CommandSuccess<ImportResult>> failure) {
                showCommitFailure(failure);
                return;
            }
            CommandSuccess<ImportResult> success =
                    ((Result.Success<CommandSuccess<ImportResult>>) committed).value();
            if (success == null || success.value() == null) {
                showCommitFailure(Result.Failure.of(ErrorCode.INTERNAL_ERROR,
                        "提交结果缺少导入批次。"));
                return;
            }
            if (success.committed()) {
                showResult(success.value());
                return;
            }
            session = committingSession;
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.WARNING);
            previewErrorLabel.setText("该导入批次已存在，本次未新增写入；可按需继续导入。");
            operationStatus.setText("提交未新增数据；未显示新的成功结果。");
            updateControls();
        }, error -> showCommitFailure(Result.Failure.of(ErrorCode.INTERNAL_ERROR,
                "提交导入失败：" + exceptionText(error))), true);
    }

    public Stage stage() {
        return stage;
    }

    void selectFileForTest(Path path) {
        selectFile(path);
    }

    List<String> stepLabelsForTest() {
        return stepLabels.stream().map(JLabel::getText).toList();
    }

    boolean dropAreaVisibleForTest() {
        return uploadPanel.isVisible();
    }

    boolean fileCardVisibleForTest() {
        return fileCard.isVisible();
    }

    String fileErrorTextForTest() {
        return fileErrorLabel.isVisible() ? fileErrorLabel.getText() : "";
    }

    boolean generatePreviewEnabledForTest() {
        return generatePreviewButton.isEnabled();
    }

    void setMappingColumnForTest(String key, String column) {
        MappingField field = mappingFields.get(key);
        if (field == null) {
            throw new IllegalArgumentException("Unknown mapping field: " + key);
        }
        field.combo().setSelectedItem(column == null ? field.placeholder() : column);
    }

    ImportColumnMapping confirmedMappingForTest() {
        return confirmedMapping();
    }

    boolean aiEnabledForTest() {
        return aiToggle.isSelected();
    }

    void setAiEnabledForTest(boolean enabled) {
        aiToggle.setSelected(enabled);
        saveAiPreference(enabled);
    }

    String aiFallbackTextForTest() {
        return aiFallbackLabel.isVisible() ? aiFallbackLabel.getText() : "";
    }

    String summaryTextForTest() {
        return renderSummaryText(session.summary());
    }

    int selectionColumnCountForTest() {
        int count = 0;
        for (int column = 0; column < rowsModel.getColumnCount(); column++) {
            if (rowsModel.getColumnClass(column) == Boolean.class) {
                count++;
            }
        }
        return count;
    }

    JTable rowsTableForTest() {
        return rowsTable;
    }

    JButton commitButtonForTest() {
        return commitButton;
    }

    void selectRowForTest(String rowId) {
        int row = rowsModel.indexOf(rowId);
        if (row >= 0) {
            rowsTable.setRowSelectionInterval(row, row);
            loadRowDetails(rowsModel.rowAt(row));
        }
    }

    void setRowEditorForTest(String date, BillType type, String amount, String purpose,
                             UUID categoryId) {
        editorDate.setText(date);
        editorType.setSelectedItem(type);
        editorAmount.setText(amount);
        editorPurpose.setText(purpose);
        selectCategory(editorCategory, categoryId);
    }

    ImportRowEditCommand applyRowEditorForTest() {
        ImportRowDraft row = selectedRow();
        if (row == null) {
            return null;
        }
        applyRowEditor();
        return new ImportRowEditCommand(row.rowId(), editorDate.getText(), selectedEditorType(),
                editorAmount.getText(), editorPurpose.getText(), selectedCategoryId(editorCategory),
                row.selected());
    }

    void toggleRowSelectedForTest(String rowId, boolean selected) {
        ImportRowDraft row = findRow(rowId);
        if (row != null) {
            requestSelectionChange(row, selected);
        }
    }

    void applyBatchDecisionForTest(ImportBatchDecisionType type, UUID categoryId) {
        applyBatchDecision(type, categoryId);
    }

    ImportSession sessionForTest() {
        return session;
    }

    ImportResult resultForTest() {
        return result;
    }

    boolean rePreviewPathVisibleForTest() {
        return repreviewButton.isVisible();
    }

    boolean editablePreviewAbsentForTest() {
        return session == null && rowsModel.getRowCount() == 0;
    }

    String resultSuccessfulTextForTest() {
        return successfulRowsLabel.getText();
    }

    boolean executorShutdownForTest() {
        return executor.isShutdown();
    }

    public void setPreviewSessionForTest(ImportSession previewSession) {
        requireEventDispatchThread();
        session = Objects.requireNonNull(previewSession, "previewSession");
        commitRequiresRepreview = false;
        setStage(Stage.PREVIEW_ROWS);
        renderPreview(List.of(), 0);
    }

    public void showCommitFailureForTest(Result.Failure<CommandSuccess<ImportResult>> failure) {
        requireEventDispatchThread();
        showCommitFailure(failure);
    }

    private void styleImportButtons() {
        com.starflow.ui.component.UIComponents.stylePrimaryButton(chooseFileButton);
        com.starflow.ui.component.UIComponents.stylePrimaryButton(continueFileButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(removeFileButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(previousToFileButton);
        com.starflow.ui.component.UIComponents.stylePrimaryButton(generatePreviewButton);
        com.starflow.ui.component.UIComponents.styleSoftButton(reidentifyButton);
        com.starflow.ui.component.UIComponents.styleSoftButton(repreviewButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(applyRowEditButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(useFileButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(useAiButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(assignCategoryButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(useDefaultButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(skipInvalidButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(previousToMappingButton);
        com.starflow.ui.component.UIComponents.stylePrimaryButton(commitButton);
        com.starflow.ui.component.UIComponents.stylePrimaryButton(viewBatchButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(continueImportButton);
        com.starflow.ui.component.UIComponents.styleSecondaryButton(returnToBillsButton);
        com.starflow.ui.component.UIComponents.styleGhostButton(cancelButton);
    }

    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setOpaque(false);
        panel.add(com.starflow.ui.component.UIComponents.pageHeader("导入账单",
                "选择本地 CSV，确认识别结果，逐行处理后可原子写入账本。"), BorderLayout.NORTH);

        JPanel steps = com.starflow.ui.component.UIComponents.card(
                new GridLayout(1, STEP_LABELS.length, 10, 0));
        steps.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        for (String text : STEP_LABELS) {
            JLabel label = new JLabel(text, SwingConstants.CENTER);
            label.setOpaque(true);
            label.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
            label.setFont(UiTokens.uiFont(13, Font.BOLD));
            stepLabels.add(label);
            steps.add(label);
        }
        panel.add(steps, BorderLayout.CENTER);
        return panel;
    }

    private JPanel selectFileCard() {
        JPanel card = com.starflow.ui.component.UIComponents.card(new BorderLayout(0, 18));

        JPanel platformBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        platformBar.setOpaque(false);
        JLabel platformLabel = com.starflow.ui.component.UIComponents.fieldLabel("来源平台");
        platformBar.add(platformLabel);
        platformCombo.setPreferredSize(new Dimension(168, UiTokens.CONTROL_HEIGHT));
        platformBar.add(platformCombo);
        JLabel hint = com.starflow.ui.component.UIComponents.secondary(
                "仅支持本地 UTF-8 CSV；Excel 请先导出为 CSV。");
        platformBar.add(Box.createHorizontalStrut(6));
        platformBar.add(hint);
        card.add(platformBar, BorderLayout.NORTH);

        uploadPanel.setOpaque(false);
        JPanel dropZone = com.starflow.ui.component.UIComponents.roundedBox(
                new GridBagLayout(), 16, UiTokens.ELEVATED_BG, UiTokens.BORDER_STRONG,
                true, new Insets(44, 24, 44, 24));
        JPanel dropInner = new JPanel();
        dropInner.setOpaque(false);
        dropInner.setLayout(new BoxLayout(dropInner, BoxLayout.Y_AXIS));

        JPanel iconBadge = com.starflow.ui.component.UIComponents.roundedBox(
                new BorderLayout(), 14, UiTokens.BRAND_SUBTLE, UiTokens.BRAND_BORDER,
                false, new Insets(12, 12, 12, 12));
        iconBadge.setMaximumSize(new Dimension(48, 48));
        iconBadge.setAlignmentX(Component.CENTER_ALIGNMENT);
        iconBadge.add(new JLabel(com.starflow.ui.theme.IconLoader.load("upload", 22, UiTokens.BRAND)),
                BorderLayout.CENTER);

        dropTitleLabel.setFont(UiTokens.uiFont(17, Font.BOLD));
        dropTitleLabel.setForeground(UiTokens.TEXT_PRIMARY);
        dropTitleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        dropHintLabel.setFont(UiTokens.uiFont(13, Font.PLAIN));
        dropHintLabel.setForeground(UiTokens.TEXT_SECONDARY);
        dropHintLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        chooseFileRow.setOpaque(false);
        chooseFileRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        chooseFileButton.setPreferredSize(new Dimension(148, 38));
        chooseFileRow.add(chooseFileButton);

        dropInner.add(iconBadge);
        dropInner.add(Box.createVerticalStrut(14));
        dropInner.add(dropTitleLabel);
        dropInner.add(Box.createVerticalStrut(6));
        dropInner.add(dropHintLabel);
        dropInner.add(Box.createVerticalStrut(18));
        dropInner.add(chooseFileRow);
        dropZone.add(dropInner);
        dropZone.setTransferHandler(new LocalFileDropHandler());
        uploadPanel.add(dropZone, BorderLayout.CENTER);

        fileCard.setOpaque(true);
        fileCard.setBackground(UiTokens.ELEVATED_BG);
        fileCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BRAND_BORDER),
                BorderFactory.createEmptyBorder(20, 22, 20, 22)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 0, 6, 14);
        fileNameLabel.setFont(UiTokens.uiFont(16, Font.BOLD));
        fileNameLabel.setForeground(UiTokens.TEXT_PRIMARY);
        fileCard.add(fileNameLabel, gbc);
        gbc.gridy++;
        fileSizeLabel.setForeground(UiTokens.TEXT_SECONDARY);
        fileCard.add(fileSizeLabel, gbc);
        gbc.gridy++;
        fileSourceLabel.setForeground(UiTokens.TEXT_SECONDARY);
        fileCard.add(fileSourceLabel, gbc);
        gbc.gridy = 0;
        gbc.gridx = 1;
        gbc.gridheight = 3;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.EAST;
        JPanel fileActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        fileActions.setOpaque(false);
        fileActions.add(removeFileButton);
        fileActions.add(continueFileButton);
        fileCard.add(fileActions, gbc);
        fileCard.setVisible(false);

        JPanel centerHolder = new JPanel(new GridBagLayout());
        centerHolder.setOpaque(false);
        GridBagConstraints holderGbc = new GridBagConstraints();
        holderGbc.gridx = 0;
        holderGbc.gridy = 0;
        holderGbc.weightx = 1.0;
        holderGbc.weighty = 1.0;
        holderGbc.fill = GridBagConstraints.BOTH;
        centerHolder.add(uploadPanel, holderGbc);
        holderGbc.gridy = 1;
        holderGbc.weighty = 0.0;
        holderGbc.fill = GridBagConstraints.HORIZONTAL;
        holderGbc.anchor = GridBagConstraints.NORTH;
        centerHolder.add(fileCard, holderGbc);
        card.add(centerHolder, BorderLayout.CENTER);

        fileErrorLabel.setForeground(UiTokens.ERROR);
        fileErrorLabel.setFont(UiTokens.uiFont(13, Font.PLAIN));
        fileErrorLabel.setVisible(false);
        card.add(fileErrorLabel, BorderLayout.SOUTH);
        return card;
    }

    private JPanel mappingCard() {
        JPanel card = new JPanel(new BorderLayout(0, 12));
        card.setBackground(UiTokens.CONTENT_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(16, 18, 16, 18)));

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        JLabel intro = new JLabel("系统已自动识别列；必填项缺失时才需要手动选择。");
        intro.setForeground(UiTokens.TEXT_SECONDARY);
        content.add(intro);
        content.add(Box.createVerticalStrut(12));

        for (MappingField field : createMappingFields()) {
            content.add(mappingRow(field));
            content.add(Box.createVerticalStrut(6));
        }
        content.add(Box.createVerticalStrut(8));

        JLabel sampleTitle = new JLabel("前 3 行脱敏样例");
        sampleTitle.setFont(UiTokens.uiFont(14, Font.BOLD));
        content.add(sampleTitle);
        content.add(Box.createVerticalStrut(6));
        sampleArea.setEditable(false);
        sampleArea.setLineWrap(false);
        sampleArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        sampleArea.setBackground(UiTokens.ELEVATED_BG);
        sampleArea.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JScrollPane sampleScroll = new JScrollPane(sampleArea);
        sampleScroll.setPreferredSize(new Dimension(520, 150));
        sampleScroll.setMinimumSize(new Dimension(320, 120));
        content.add(sampleScroll);
        content.add(Box.createVerticalStrut(12));

        JPanel aiRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        aiRow.setOpaque(false);
        aiRow.add(aiToggle);
        aiRow.add(aiPreferenceState);
        aiRow.add(new JLabel("AI 仅提供分类候选；不可用时自动回退普通导入。"));
        content.add(aiRow);
        content.add(Box.createVerticalStrut(10));

        mappingErrorLabel.setForeground(UiTokens.ERROR);
        mappingErrorLabel.setVisible(false);
        content.add(mappingErrorLabel);
        JPanel staleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        staleRow.setOpaque(false);
        staleRow.add(reidentifyButton);
        content.add(staleRow);

        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        card.add(scroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(previousToFileButton);
        actions.add(generatePreviewButton);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel previewCard() {
        JPanel card = new JPanel(new BorderLayout(0, 10));
        card.setOpaque(false);

        JPanel statusPanel = new JPanel();
        statusPanel.setOpaque(true);
        statusPanel.setBackground(UiTokens.CONTENT_BG);
        statusPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        statusPanel.setLayout(new BoxLayout(statusPanel, BoxLayout.Y_AXIS));
        summaryLabel.setFont(UiTokens.uiFont(13, Font.BOLD));
        summaryLabel.setForeground(UiTokens.TEXT_PRIMARY);
        commitBlockLabel.setForeground(UiTokens.WARNING);
        aiFallbackLabel.setForeground(UiTokens.WARNING);
        previewErrorLabel.setForeground(UiTokens.ERROR);
        aiFallbackLabel.setVisible(false);
        previewErrorLabel.setVisible(false);
        statusPanel.add(summaryLabel);
        statusPanel.add(commitBlockLabel);
        statusPanel.add(aiFallbackLabel);
        statusPanel.add(previewErrorLabel);
        JPanel rePreviewRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        rePreviewRow.setOpaque(false);
        rePreviewRow.add(repreviewButton);
        statusPanel.add(rePreviewRow);
        card.add(statusPanel, BorderLayout.NORTH);

        configureRowsTable();
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, rowsScroll, rowDetailsPanel());
        split.setResizeWeight(0.70);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(8);
        card.add(split, BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 6));
        actions.setOpaque(false);
        JPanel batchActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        batchActions.setOpaque(false);
        batchActions.add(new JLabel("批量处理"));
        batchCategory.setPreferredSize(new Dimension(155, UiTokens.CONTROL_HEIGHT));
        batchActions.add(batchCategory);
        batchActions.add(useFileButton);
        batchActions.add(useAiButton);
        batchActions.add(assignCategoryButton);
        batchActions.add(useDefaultButton);
        batchActions.add(skipInvalidButton);
        actions.add(batchActions, BorderLayout.CENTER);

        JPanel commitActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        commitActions.setOpaque(false);
        commitActions.add(previousToMappingButton);
        commitActions.add(commitButton);
        actions.add(commitActions, BorderLayout.EAST);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel rowDetailsPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 6));
        panel.setBackground(UiTokens.CONTENT_BG);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        addEditorField(form, 0, 0, "日期", editorDate);
        addEditorField(form, 1, 0, "收支类型", editorType);
        addEditorField(form, 2, 0, "金额", editorAmount);
        addEditorField(form, 0, 1, "用途", editorPurpose);
        addEditorField(form, 1, 1, "分类", editorCategory);
        addEditorField(form, 2, 1, "选择状态", editorSelection);
        panel.add(form, BorderLayout.NORTH);

        editorDetails.setEditable(false);
        editorDetails.setLineWrap(true);
        editorDetails.setWrapStyleWord(true);
        editorDetails.setBackground(UiTokens.ELEVATED_BG);
        editorDetails.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        panel.add(new JScrollPane(editorDetails), BorderLayout.CENTER);

        JPanel action = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        action.setOpaque(false);
        action.add(applyRowEditButton);
        panel.add(action, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel resultCard() {
        JPanel outer = new JPanel(new GridBagLayout());
        outer.setOpaque(false);
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(UiTokens.CONTENT_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTokens.BORDER),
                BorderFactory.createEmptyBorder(30, 42, 30, 42)));
        card.setPreferredSize(new Dimension(650, 430));

        JLabel title = new JLabel("导入完成");
        title.setFont(UiTokens.uiFont(24, Font.BOLD));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(title);
        card.add(Box.createVerticalStrut(24));
        for (JLabel label : List.of(successfulRowsLabel, duplicateSkippedLabel,
                invalidSkippedLabel, retainedDuplicateLabel, totalSkippedLabel, countEquationLabel)) {
            label.setFont(UiTokens.uiFont(15, Font.PLAIN));
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            card.add(label);
            card.add(Box.createVerticalStrut(10));
        }
        card.add(Box.createVerticalStrut(12));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        actions.add(viewBatchButton);
        actions.add(continueImportButton);
        actions.add(returnToBillsButton);
        card.add(actions);
        outer.add(card);
        return outer;
    }

    private JPanel footer() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setOpaque(false);
        operationStatus.setForeground(UiTokens.TEXT_SECONDARY);
        busyLabel.setForeground(UiTokens.BRAND);
        busyLabel.setFont(UiTokens.uiFont(12, Font.BOLD));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(operationStatus);
        left.add(busyLabel);
        panel.add(left, BorderLayout.CENTER);
        panel.add(cancelButton, BorderLayout.EAST);
        return panel;
    }

    private void wireActions() {
        chooseFileButton.addActionListener(event -> chooseFile());
        removeFileButton.addActionListener(event -> removeSelectedFile());
        continueFileButton.addActionListener(event -> continueToMapping());
        previousToFileButton.addActionListener(event -> backToFileSelection());
        generatePreviewButton.addActionListener(event -> generatePreview());
        reidentifyButton.addActionListener(event -> reidentifyFile());
        aiToggle.addActionListener(event -> {
            if (!updatingAiToggle) {
                saveAiPreference(aiToggle.isSelected());
            }
        });
        previousToMappingButton.addActionListener(event -> backToMapping());
        repreviewButton.addActionListener(event -> backToMappingForRepreview());
        applyRowEditButton.addActionListener(event -> applyRowEditor());
        useFileButton.addActionListener(event -> applyBatchDecision(ImportBatchDecisionType.USE_FILE, null));
        useAiButton.addActionListener(event -> applyBatchDecision(ImportBatchDecisionType.USE_AI, null));
        assignCategoryButton.addActionListener(event ->
                applyBatchDecision(ImportBatchDecisionType.ASSIGN_CATEGORY, selectedCategoryId(batchCategory)));
        useDefaultButton.addActionListener(event -> applyBatchDecision(ImportBatchDecisionType.USE_DEFAULT, null));
        skipInvalidButton.addActionListener(event -> applyBatchDecision(ImportBatchDecisionType.SKIP_INVALID, null));
        commitButton.addActionListener(event -> commitImport());
        cancelButton.addActionListener(event -> resetToSelectFile());
        viewBatchButton.addActionListener(event -> {
            if (result != null) {
                viewBatchAction.accept(result.batch().id(), result.latestOccurredDate());
            }
        });
        continueImportButton.addActionListener(event -> resetToSelectFile());
        returnToBillsButton.addActionListener(event -> returnToBillsAction.run());
        platformCombo.addActionListener(event -> renderFileCard());
        editorType.addActionListener(event -> {
            if (!updatingEditor) {
                refreshEditorCategories(null);
            }
        });
        rowsTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                ImportRowDraft row = selectedRow();
                if (row != null) {
                    loadRowDetails(row);
                }
            }
        });
        rowsTable.getColumnModel().getColumn(0).setMaxWidth(58);
        rowsTable.getColumnModel().getColumn(0).setMinWidth(58);
    }

    private void chooseFile() {
        if (busy) {
            return;
        }
        JFileChooser chooser = new JFileChooser(selectedFile == null ? null : selectedFile.getParent().toFile());
        chooser.setDialogTitle("选择 CSV 账单文件");
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter("CSV 文件 (*.csv)", "csv"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            selectFile(chooser.getSelectedFile().toPath());
        }
    }

    private void removeSelectedFile() {
        if (busy) {
            return;
        }
        selectedFile = null;
        selectedFileSize = -1L;
        parsed = null;
        session = null;
        showUploadEntry(true, true);
        fileCard.setVisible(false);
        fileErrorLabel.setVisible(false);
        operationStatus.setText("请选择要导入的 CSV 文件。");
        renderFileCard();
    }

    private void backToFileSelection() {
        if (busy) {
            return;
        }
        parsed = null;
        session = null;
        mappingErrorLabel.setVisible(false);
        setStage(Stage.SELECT_FILE);
        showUploadEntry(selectedFile == null, true);
        fileCard.setVisible(selectedFile != null);
    }

    private void backToMapping() {
        if (busy) {
            return;
        }
        session = null;
        rowsModel.setRows(List.of());
        commitRequiresRepreview = false;
        previewErrorLabel.setVisible(false);
        repreviewButton.setVisible(false);
        setStage(Stage.CONFIRM_MAPPING);
    }

    private void backToMappingForRepreview() {
        session = null;
        rowsModel.setRows(List.of());
        commitRequiresRepreview = false;
        previewErrorLabel.setVisible(false);
        repreviewButton.setVisible(false);
        setStage(Stage.CONFIRM_MAPPING);
        operationStatus.setText("请重新生成预览；不会自动重放。");
    }

    private void reidentifyFile() {
        if (selectedFile == null) {
            return;
        }
        parsed = null;
        session = null;
        mappingErrorLabel.setVisible(false);
        setStage(Stage.SELECT_FILE);
        showUploadEntry(false, false);
        fileCard.setVisible(true);
        fileErrorLabel.setForeground(UiTokens.WARNING);
        fileErrorLabel.setText("文件或账本内容已变化，请点击“继续”重新识别。");
        fileErrorLabel.setVisible(true);
    }

    private void resetToSelectFile() {
        if (busy) {
            return;
        }
        selectedFile = null;
        selectedFileSize = -1L;
        parsed = null;
        session = null;
        result = null;
        editingRowId = null;
        commitRequiresRepreview = false;
        rowsModel.setRows(List.of());
        fileErrorLabel.setVisible(false);
        mappingErrorLabel.setVisible(false);
        previewErrorLabel.setVisible(false);
        repreviewButton.setVisible(false);
        aiFallbackLabel.setVisible(false);
        showUploadEntry(true, true);
        fileCard.setVisible(false);
        platformCombo.setSelectedItem(BillSource.WECHAT);
        operationStatus.setText("请选择要导入的 CSV 文件。");
        setStage(Stage.SELECT_FILE);
        renderFileCard();
    }

    private void renderStage() {
        stageLayout.show(stageCards, stage.name());
        int active = stage.ordinal();
        for (int index = 0; index < stepLabels.size(); index++) {
            JLabel label = stepLabels.get(index);
            boolean current = index == active;
            boolean completed = index < active;
            label.setBackground(current ? UiTokens.BRAND_SOFT
                    : completed ? UiTokens.INCOME_SOFT : UiTokens.ELEVATED_BG);
            label.setForeground(current ? UiTokens.BRAND
                    : completed ? UiTokens.INCOME : UiTokens.TEXT_TERTIARY);
            label.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(current ? UiTokens.BRAND
                            : completed ? UiTokens.INCOME_BORDER : UiTokens.BORDER),
                    BorderFactory.createEmptyBorder(9, 12, 9, 12)));
        }
        cancelButton.setVisible(stage != Stage.RESULT);
        updateControls();
    }

    private void setStage(Stage next) {
        stage = Objects.requireNonNull(next, "next");
        renderStage();
    }

    private void renderFileCard() {
        if (selectedFile == null) {
            fileNameLabel.setText("尚未选择文件");
            fileSizeLabel.setText(" ");
            fileSourceLabel.setText(" ");
            fileCard.setVisible(false);
            showUploadEntry(true, true);
            return;
        }
        fileNameLabel.setText(selectedFile.getFileName().toString());
        fileSizeLabel.setText("大小：" + formatFileSize(selectedFileSize));
        BillSource platform = selectedPlatform();
        fileSourceLabel.setText("来源平台：" + sourceLabel(platform));
        showUploadEntry(false, false);
        fileCard.setVisible(true);
        updateControls();
        revalidate();
        repaint();
    }

    private void showUploadEntry(boolean visible, boolean mainEntry) {
        uploadPanel.setVisible(visible);
        dropTitleLabel.setVisible(mainEntry);
        dropHintLabel.setVisible(mainEntry);
        chooseFileRow.setVisible(mainEntry);
    }

    private void setFileError(String message) {
        fileErrorLabel.setText(message);
        fileErrorLabel.setForeground(UiTokens.ERROR);
        fileErrorLabel.setVisible(true);
        revalidate();
    }

    private List<MappingField> createMappingFields() {
        List<MappingField> fields = List.of(
                mappingField("date", "日期", true),
                mappingField("amount", "金额", true),
                mappingField("type", "收支类型", true),
                mappingField("purpose", "用途", false),
                mappingField("category", "分类", false),
                mappingField("payment", "支付方式", false),
                mappingField("note", "备注", false),
                mappingField("tag", "标签", false));
        for (MappingField field : fields) {
            mappingFields.put(field.key(), field);
        }
        return fields;
    }

    private MappingField mappingField(String key, String label, boolean required) {
        String placeholder = required ? "（需要确认）" : "（不使用）";
        JComboBox<String> combo = new JComboBox<>();
        combo.addItem(placeholder);
        combo.setPreferredSize(new Dimension(260, UiTokens.CONTROL_HEIGHT));
        JLabel status = new JLabel(required ? "需要确认" : "未识别（可选）");
        return new MappingField(key, label, required, placeholder, combo, status);
    }

    private JPanel mappingRow(MappingField field) {
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.insets = new Insets(0, 0, 0, 10);
        gbc.anchor = GridBagConstraints.WEST;
        JLabel label = new JLabel(field.label() + (field.required() ? " *" : ""));
        label.setPreferredSize(new Dimension(90, UiTokens.CONTROL_HEIGHT));
        row.add(label, gbc);
        gbc.gridx = 1;
        row.add(field.combo(), gbc);
        gbc.gridx = 2;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        row.add(field.status(), gbc);
        field.combo().addActionListener(event -> {
            if (!updatingMapping) {
                renderMappingFlags();
                updateControls();
            }
        });
        return row;
    }

    private void populateMappingFields(ParsedCsvPreview preview) {
        updatingMapping = true;
        try {
            for (MappingField field : mappingFields.values()) {
                field.combo().removeAllItems();
                field.combo().addItem(field.placeholder());
                for (String header : preview.headers()) {
                    field.combo().addItem(header);
                }
                String detected = mappingValue(preview.detectedMapping(), field.key());
                field.combo().setSelectedItem(detected == null || !preview.headers().contains(detected)
                        ? field.placeholder() : detected);
            }
        } finally {
            updatingMapping = false;
        }
        renderMappingFlags();
        renderSamples(preview);
        updateControls();
    }

    private void renderMappingFlags() {
        if (parsed == null) {
            return;
        }
        for (MappingField field : mappingFields.values()) {
            String value = selectedMappingValue(field);
            boolean auto = Boolean.TRUE.equals(parsed.autoRecognizedFlags().get(field.key()))
                    && Objects.equals(value, mappingValue(parsed.detectedMapping(), field.key()));
            if (value == null) {
                field.status().setText(field.required() ? "需要确认" : "未识别（可选）");
                field.status().setForeground(field.required() ? UiTokens.WARNING : UiTokens.TEXT_TERTIARY);
            } else if (auto) {
                field.status().setText("✓ 自动识别");
                field.status().setForeground(UiTokens.SUCCESS);
            } else {
                field.status().setText("已确认");
                field.status().setForeground(UiTokens.TEXT_SECONDARY);
            }
        }
        mappingErrorLabel.setVisible(false);
    }

    private void renderSamples(ParsedCsvPreview preview) {
        if (preview.headers().isEmpty() || preview.sampleRows().isEmpty()) {
            sampleArea.setText("没有可展示的数据样例。");
            return;
        }
        StringBuilder text = new StringBuilder(String.join(" | ", preview.headers())).append('\n');
        int limit = Math.min(3, preview.sampleRows().size());
        for (int row = 0; row < limit; row++) {
            List<String> cells = preview.sampleRows().get(row);
            List<String> values = new ArrayList<>();
            for (int index = 0; index < preview.headers().size(); index++) {
                values.add(maskSampleCell(index < cells.size() ? cells.get(index) : ""));
            }
            text.append(String.join(" | ", values)).append('\n');
        }
        sampleArea.setText(text.toString());
        sampleArea.setCaretPosition(0);
    }

    private void renderAiToggle() {
        updatingAiToggle = true;
        try {
            aiToggle.setSelected(preferencesSource.get().importAiEnabled());
        } finally {
            updatingAiToggle = false;
        }
        aiToggle.setText(aiToggle.isSelected() ? "AI 增强导入：开启" : "AI 增强导入：关闭");
        aiPreferenceState.setText(aiToggle.isSelected() ? "已开启" : "关闭（默认）");
        aiPreferenceState.setForeground(aiToggle.isSelected() ? UiTokens.BRAND : UiTokens.TEXT_TERTIARY);
    }

    private void saveAiPreference(boolean enabled) {
        aiToggle.setText(enabled ? "AI 增强导入：开启" : "AI 增强导入：关闭");
        aiPreferenceState.setText(enabled ? "已开启" : "关闭（默认）");
        aiPreferenceState.setForeground(enabled ? UiTokens.BRAND : UiTokens.TEXT_TERTIARY);
        UiPreferences current = preferencesSource.get();
        UiPreferences updated = new UiPreferences(current.sidebarCollapsed(), enabled,
                current.lastViewMode(), current.lastSelectedDate(), current.lastCalendarMetric(),
                current.lastCategoryIds(), current.lastTagIds());
        submitSilent(() -> preferenceSaver.save(updated), saved -> {
            if (saved instanceof Result.Failure<Void> failure) {
                operationStatus.setText("AI 导入偏好保存失败：" + failureText(failure));
            }
        }, error -> operationStatus.setText("AI 导入偏好保存失败：" + exceptionText(error)));
    }

    private void configureRowsTable() {
        rowsTable.setFillsViewportHeight(true);
        rowsTable.setRowHeight(32);
        rowsTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        rowsTable.setRowSelectionAllowed(true);
        rowsTable.setCellSelectionEnabled(false);
        rowsTable.getTableHeader().setReorderingAllowed(false);
        rowsTable.setDefaultRenderer(Boolean.class, new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setHorizontalAlignment(SwingConstants.CENTER);
                setText(Boolean.TRUE.equals(value) ? "✓" : "");
            }
        });
        rowsTable.setDefaultRenderer(String.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                           boolean focused, int row, int column) {
                Component component = super.getTableCellRendererComponent(
                        table, value, selected, focused, row, column);
                ImportRowDraft draft = rowsModel.rowAt(row);
                if (!selected && draft != null) {
                    if (draft.invalid()) {
                        component.setForeground(UiTokens.ERROR);
                    } else if (draft.decisionState() == ImportDecisionState.CONFLICT) {
                        component.setForeground(UiTokens.WARNING);
                    } else if (draft.duplicate()) {
                        component.setForeground(UiTokens.TEXT_SECONDARY);
                    } else {
                        component.setForeground(UiTokens.TEXT_PRIMARY);
                    }
                }
                return component;
            }
        });
    }

    private void renderPreview(List<String> selectedRowIds, int verticalScroll) {
        if (session == null) {
            return;
        }
        List<String> selectedIds = currentSelections();
        if (selectedRowIds != null && !selectedRowIds.isEmpty()) {
            selectedIds = selectedRowIds;
        }
        rowsModel.setRows(session.rows());
        ImportSessionSummary summary = session.summary();
        summaryLabel.setText(renderSummaryText(summary));
        commitBlockLabel.setText(summary.canCommit()
                ? "提交门禁：已满足。" : "提交门禁：" + summary.commitBlockReason());
        commitBlockLabel.setForeground(summary.canCommit() ? UiTokens.SUCCESS : UiTokens.WARNING);
        aiFallbackLabel.setVisible(session.aiRequested() && !session.aiEffective());
        aiFallbackLabel.setText(session.aiRequested() && !session.aiEffective()
                ? "AI 不可用，已回退普通导入：" + (session.aiFallbackReason().isBlank()
                ? "未提供服务原因。" : session.aiFallbackReason()) : " ");
        refreshBatchCategoryChoices();
        restoreSelections(selectedIds);
        SwingUtilities.invokeLater(() -> rowsScroll.getVerticalScrollBar().setValue(verticalScroll));
        if (editingRowId != null && findRow(editingRowId) != null) {
            loadRowDetails(findRow(editingRowId));
        } else if (!rowsTable.getSelectionModel().isSelectionEmpty()) {
            loadRowDetails(selectedRow());
        }
        updateControls();
    }

    private void replaceSession(ImportSession updated, String selectedRowId) {
        int vertical = rowsScroll.getVerticalScrollBar().getValue();
        List<String> selected = currentSelections();
        if (selectedRowId != null && !selected.contains(selectedRowId)) {
            selected = new ArrayList<>(selected);
            selected.add(selectedRowId);
        }
        session = updated;
        editingRowId = selectedRowId;
        renderPreview(selected, vertical);
        operationStatus.setText("导入预览已更新。");
    }

    private void requestSelectionChange(ImportRowDraft row, boolean selected) {
        if (busy || session == null) {
            return;
        }
        ImportRowEditCommand edit = new ImportRowEditCommand(row.rowId(), row.dateText(), row.type(),
                row.amountText(), row.purpose(), row.selectedCategoryId(), selected);
        runOperation(() -> importService.updateRow(snapshotSource.get(), session, edit), updated -> {
            replaceSession(updated, row.rowId());
        }, error -> {
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.ERROR);
            previewErrorLabel.setText("更新行选择失败：" + exceptionText(error));
        }, false);
    }

    private void loadRowDetails(ImportRowDraft row) {
        if (row == null) {
            return;
        }
        updatingEditor = true;
        try {
            editingRowId = row.rowId();
            editorDate.setText(row.dateText());
            editorType.setSelectedItem(row.type() == null ? BillType.EXPENSE : row.type());
            editorAmount.setText(row.amountText());
            editorPurpose.setText(row.purpose());
            refreshEditorCategories(row.selectedCategoryId());
            editorSelection.setText(row.selected() ? "已选中" : "未选中");
            editorDetails.setText(detailText(row));
            editorDetails.setCaretPosition(0);
        } finally {
            updatingEditor = false;
        }
        updateControls();
    }

    private void refreshEditorCategories(UUID selectedId) {
        updatingEditor = true;
        try {
            BillType type = selectedEditorType();
            editorCategory.removeAllItems();
            editorCategory.addItem(null);
            AppSnapshot snapshot = snapshotSource.get();
            if (snapshot != null) {
                for (Category category : snapshot.data().categories()) {
                    if (category.enabled() && type != null && category.scope().supports(type)) {
                        editorCategory.addItem(category);
                    }
                }
            }
            editorCategory.setRenderer(categoryRenderer());
            selectCategory(editorCategory, selectedId);
        } finally {
            updatingEditor = false;
        }
    }

    private void applyRowEditor() {
        if (busy || session == null || editingRowId == null) {
            return;
        }
        ImportRowDraft current = findRow(editingRowId);
        if (current == null) {
            return;
        }
        ImportRowEditCommand edit = new ImportRowEditCommand(editingRowId, editorDate.getText(),
                selectedEditorType(), editorAmount.getText(), editorPurpose.getText(),
                selectedCategoryId(editorCategory), current.selected());
        runOperation(() -> importService.updateRow(snapshotSource.get(), session, edit), updated -> {
            replaceSession(updated, editingRowId);
        }, error -> {
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.ERROR);
            previewErrorLabel.setText("行内修改失败：" + exceptionText(error));
        }, false);
    }

    private void applyBatchDecision(ImportBatchDecisionType type, UUID categoryId) {
        if (busy || session == null) {
            return;
        }
        if (countSelectedTargets(session, type) == 0) {
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.WARNING);
            previewErrorLabel.setText(batchTargetPrompt(type));
            return;
        }
        if (type == ImportBatchDecisionType.ASSIGN_CATEGORY && categoryId == null) {
            previewErrorLabel.setVisible(true);
            previewErrorLabel.setForeground(UiTokens.WARNING);
            previewErrorLabel.setText("请先选择要批量指定的分类。");
            return;
        }
        ImportBatchDecisionCommand command = new ImportBatchDecisionCommand(type, categoryId);
        runOperation(() -> importService.applyBatchDecision(snapshotSource.get(), session, command),
                updated -> replaceSession(updated, editingRowId),
                error -> {
                    previewErrorLabel.setVisible(true);
                    previewErrorLabel.setForeground(UiTokens.ERROR);
                    previewErrorLabel.setText("批量处理失败：" + exceptionText(error));
                }, false);
    }

    private void showBuildFailure(Result.Failure<ImportSession> failure) {
        mappingErrorLabel.setForeground(UiTokens.ERROR);
        mappingErrorLabel.setText(failureText(failure));
        mappingErrorLabel.setVisible(true);
        boolean stale = failure.code() == ErrorCode.IMPORT_PREVIEW_STALE;
        reidentifyButton.setVisible(stale);
        if (stale) {
            mappingErrorLabel.setText(failureText(failure) + " 请重新识别文件后再生成预览。");
        }
    }

    private void showCommitFailure(Result.Failure<CommandSuccess<ImportResult>> failure) {
        previewErrorLabel.setVisible(true);
        previewErrorLabel.setForeground(failure.code() == ErrorCode.IMPORT_PREVIEW_STALE
                ? UiTokens.WARNING : UiTokens.ERROR);
        if (failure.code() == ErrorCode.IMPORT_PREVIEW_STALE) {
            commitRequiresRepreview = true;
            previewErrorLabel.setText("导入预览已过期，请重新生成预览后再提交。不会显示部分成功。"
                    + " " + failureText(failure));
            repreviewButton.setVisible(true);
        } else {
            previewErrorLabel.setText(failureText(failure) + " 当前预览、编辑和勾选已保留，可重试。");
            repreviewButton.setVisible(false);
        }
        operationStatus.setText(failure.code() == ErrorCode.IMPORT_PREVIEW_STALE
                ? "提交阻断：需要重新预览。" : "提交失败；预览已保留，可重试。");
        updateControls();
    }

    private void showResult(ImportResult imported) {
        result = imported;
        session = null;
        parsed = null;
        selectedFile = null;
        editingRowId = null;
        rowsModel.setRows(List.of());
        commitRequiresRepreview = false;
        previewErrorLabel.setVisible(false);
        repreviewButton.setVisible(false);
        ImportBatch batch = imported.batch();
        successfulRowsLabel.setText("成功写入：" + batch.acceptedRows() + " 笔");
        duplicateSkippedLabel.setText("疑似重复跳过：" + imported.duplicateSkippedCount() + " 笔");
        invalidSkippedLabel.setText("无效行跳过：" + batch.invalidRows() + " 笔");
        retainedDuplicateLabel.setText("用户保留重复：" + imported.retainedDuplicateCount() + " 笔");
        totalSkippedLabel.setText("总跳过：" + batch.skippedRows() + " 笔");
        boolean equation = batch.totalRows() == batch.acceptedRows() + batch.invalidRows() + batch.skippedRows();
        countEquationLabel.setText("计数校验：" + (equation ? "通过" : "异常")
                + "（总数 " + batch.totalRows() + " = 成功 " + batch.acceptedRows()
                + " + 无效 " + batch.invalidRows() + " + 跳过 " + batch.skippedRows() + "）");
        countEquationLabel.setForeground(equation ? UiTokens.SUCCESS : UiTokens.ERROR);
        operationStatus.setText("导入完成；当前页面只展示提交结果，不保留可编辑预览。");
        setStage(Stage.RESULT);
    }

    private void updateControls() {
        boolean idle = !busy;
        chooseFileButton.setEnabled(idle);
        platformCombo.setEnabled(idle);
        removeFileButton.setEnabled(idle && selectedFile != null);
        continueFileButton.setEnabled(idle && selectedFile != null);
        previousToFileButton.setEnabled(idle);
        generatePreviewButton.setEnabled(idle && mappingReady());
        aiToggle.setEnabled(idle);
        for (MappingField field : mappingFields.values()) {
            field.combo().setEnabled(idle);
        }
        boolean previewEditable = idle && session != null && !commitRequiresRepreview;
        rowsTable.setEnabled(previewEditable);
        previousToMappingButton.setEnabled(idle);
        applyRowEditButton.setEnabled(previewEditable && editingRowId != null);
        editorDate.setEnabled(previewEditable);
        editorType.setEnabled(previewEditable);
        editorAmount.setEnabled(previewEditable);
        editorPurpose.setEnabled(previewEditable);
        editorCategory.setEnabled(previewEditable);
        batchCategory.setEnabled(previewEditable);
        updateBatchButtons(previewEditable);
        commitButton.setEnabled(previewEditable && session != null && session.summary().canCommit());
        cancelButton.setEnabled(idle);
        cancelButton.setText(commitInProgress ? "提交中 BUSY" : "取消导入");
        busyLabel.setText(busy ? "处理中，请稍候…" : " ");
    }

    private void updateBatchButtons(boolean enabled) {
        boolean aiAvailable = session != null && session.aiEffective();
        useFileButton.setEnabled(enabled && countSelectedTargets(session, ImportBatchDecisionType.USE_FILE) > 0);
        useAiButton.setEnabled(enabled && aiAvailable
                && countSelectedTargets(session, ImportBatchDecisionType.USE_AI) > 0);
        assignCategoryButton.setEnabled(enabled
                && countSelectedTargets(session, ImportBatchDecisionType.ASSIGN_CATEGORY) > 0);
        useDefaultButton.setEnabled(enabled
                && countSelectedTargets(session, ImportBatchDecisionType.USE_DEFAULT) > 0);
        skipInvalidButton.setEnabled(enabled
                && countSelectedTargets(session, ImportBatchDecisionType.SKIP_INVALID) > 0);
    }

    private boolean mappingReady() {
        return parsed != null && confirmedMapping().hasAllRequiredColumns();
    }

    private ImportColumnMapping confirmedMapping() {
        return new ImportColumnMapping(selectedMappingValue(mappingFields.get("date")),
                selectedMappingValue(mappingFields.get("amount")),
                selectedMappingValue(mappingFields.get("type")),
                selectedMappingValue(mappingFields.get("purpose")),
                selectedMappingValue(mappingFields.get("category")),
                selectedMappingValue(mappingFields.get("payment")),
                selectedMappingValue(mappingFields.get("note")),
                selectedMappingValue(mappingFields.get("tag")));
    }

    private String selectedMappingValue(MappingField field) {
        if (field == null) {
            return null;
        }
        Object selected = field.combo().getSelectedItem();
        if (selected == null || field.placeholder().equals(selected)) {
            return null;
        }
        return selected.toString();
    }

    private BillType selectedEditorType() {
        return editorType.getSelectedItem() instanceof BillType type ? type : null;
    }

    private BillSource selectedPlatform() {
        return platformCombo.getSelectedItem() instanceof BillSource source ? source : BillSource.WECHAT;
    }

    private ImportRowDraft selectedRow() {
        int row = rowsTable.getSelectedRow();
        return row < 0 ? null : rowsModel.rowAt(row);
    }

    private ImportRowDraft findRow(String rowId) {
        if (session == null || rowId == null) {
            return null;
        }
        return session.rows().stream().filter(row -> row.rowId().equals(rowId)).findFirst().orElse(null);
    }

    private List<String> currentSelections() {
        List<String> ids = new ArrayList<>();
        for (int index : rowsTable.getSelectedRows()) {
            ImportRowDraft row = rowsModel.rowAt(index);
            if (row != null) {
                ids.add(row.rowId());
            }
        }
        return ids;
    }

    private void restoreSelections(List<String> rowIds) {
        rowsTable.clearSelection();
        if (rowIds == null || rowIds.isEmpty()) {
            return;
        }
        for (String rowId : rowIds) {
            int row = rowsModel.indexOf(rowId);
            if (row >= 0) {
                rowsTable.addRowSelectionInterval(row, row);
            }
        }
    }

    private int countSelectedTargets(ImportSession importSession, ImportBatchDecisionType type) {
        if (importSession == null) {
            return 0;
        }
        int count = 0;
        for (ImportRowDraft row : importSession.rows()) {
            if (!row.selected()) {
                continue;
            }
            boolean target = switch (type) {
                case SKIP_INVALID -> row.invalid();
                case USE_FILE, USE_AI -> !row.invalid()
                        && row.decisionState() == ImportDecisionState.CONFLICT;
                case ASSIGN_CATEGORY, USE_DEFAULT -> !row.invalid()
                        && (row.decisionState() == ImportDecisionState.CONFLICT
                        || row.decisionState() == ImportDecisionState.PENDING);
            };
            if (target) {
                count++;
            }
        }
        return count;
    }

    private String batchTargetPrompt(ImportBatchDecisionType type) {
        return switch (type) {
            case SKIP_INVALID -> "请先勾选要跳过的无效行。";
            case USE_FILE -> "请先勾选待处理的冲突行。";
            case USE_AI -> "请先勾选待处理的冲突行。";
            case ASSIGN_CATEGORY, USE_DEFAULT -> "请先勾选待处理或待确认的行。";
        };
    }

    private void refreshBatchCategoryChoices() {
        UUID selected = selectedCategoryId(batchCategory);
        batchCategory.removeAllItems();
        batchCategory.addItem(null);
        AppSnapshot snapshot = snapshotSource.get();
        if (snapshot != null) {
            for (Category category : snapshot.data().categories()) {
                if (category.enabled()) {
                    batchCategory.addItem(category);
                }
            }
        }
        batchCategory.setRenderer(categoryRenderer());
        selectCategory(batchCategory, selected);
    }

    private static void selectCategory(JComboBox<Category> combo, UUID categoryId) {
        if (categoryId == null) {
            combo.setSelectedItem(null);
            return;
        }
        for (int index = 0; index < combo.getItemCount(); index++) {
            Category category = combo.getItemAt(index);
            if (category != null && category.id().equals(categoryId)) {
                combo.setSelectedIndex(index);
                return;
            }
        }
        combo.setSelectedItem(null);
    }

    private static UUID selectedCategoryId(JComboBox<Category> combo) {
        return combo.getSelectedItem() instanceof Category category ? category.id() : null;
    }

    private static DefaultListCellRenderer categoryRenderer() {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                Category category = value instanceof Category candidate ? candidate : null;
                return super.getListCellRendererComponent(list,
                        category == null ? "请选择分类" : category.name(), index, selected, focused);
            }
        };
    }

    private String detailText(ImportRowDraft row) {
        AppSnapshot snapshot = snapshotSource.get();
        String fileCategory = row.fileCategoryId() == null ? row.fileCategoryName()
                : categoryName(snapshot, row.fileCategoryId());
        if (fileCategory == null || fileCategory.isBlank()) {
            fileCategory = "未提供";
        }
        String aiCategory = row.aiCategoryId() == null ? "未提供" : categoryName(snapshot, row.aiCategoryId());
        String selectedCategory = row.selectedCategoryId() == null ? "未选择"
                : categoryName(snapshot, row.selectedCategoryId());
        return "收支类型：" + (row.type() == null ? "未识别" : row.type())
                + " ｜ 时间：" + (row.timeText().isBlank() ? "仅日期" : row.timeText())
                + " ｜ 支付方式：" + paymentLabel(row.paymentMethod())
                + "\n备注：" + (row.note().isBlank() ? "无" : row.note())
                + "\n文件分类：" + fileCategory + " ｜ AI 分类：" + aiCategory
                + " ｜ 当前分类：" + selectedCategory
                + "\n原始行号：" + row.rowNumber() + " ｜ 决策：" + decisionLabel(row)
                + " ｜ 去重来源：" + (row.duplicateSource().isBlank() ? "无" : row.duplicateSource())
                + "\n无效原因：" + (row.invalidReason().isBlank() ? "无" : row.invalidReason());
    }

    private static String categoryName(AppSnapshot snapshot, UUID id) {
        if (snapshot == null || id == null) {
            return "未知分类";
        }
        Category category = snapshot.categoriesById().get(id);
        return category == null ? "未知分类" : category.name();
    }

    private static String paymentLabel(PaymentMethod method) {
        if (method == null) {
            return "未提供";
        }
        return switch (method) {
            case WECHAT -> "微信";
            case ALIPAY -> "支付宝";
            case BANK_CARD -> "银行卡";
            case CASH -> "现金";
            case OTHER -> "其他";
        };
    }

    private static String decisionLabel(ImportRowDraft row) {
        if (row.invalid()) {
            return "无效";
        }
        if (row.decisionState() == ImportDecisionState.CONFLICT) {
            return "待处理";
        }
        if (row.decisionState() == ImportDecisionState.PENDING) {
            return "待确认";
        }
        return row.decisionNote().isBlank() ? "已确认" : row.decisionNote();
    }

    private static String statusLabel(ImportRowDraft row) {
        if (row.invalid()) {
            return "无效";
        }
        if (row.decisionState() == ImportDecisionState.CONFLICT) {
            return "待处理";
        }
        if (row.decisionState() == ImportDecisionState.PENDING) {
            return "待确认";
        }
        if (row.duplicate()) {
            return "重复";
        }
        return "已确认";
    }

    private static String renderSummaryText(ImportSessionSummary summary) {
        if (summary == null) {
            return "导入汇总不可用。";
        }
        return "总行数 " + summary.totalRows()
                + " ｜ 可提交选中行 " + summary.selectedValidRows()
                + " ｜ 冲突 " + summary.conflictRows()
                + " ｜ 待决策 " + summary.pendingRows()
                + " ｜ 重复 " + summary.duplicateRows()
                + " ｜ 无效 " + summary.invalidRows()
                + " ｜ 选中无效行 " + summary.selectedInvalidRows()
                + " ｜ canCommit " + (summary.canCommit() ? "true" : "false");
    }

    private static String mappingValue(ImportColumnMapping mapping, String key) {
        return switch (key) {
            case "date" -> mapping.dateCol();
            case "amount" -> mapping.amountCol();
            case "type" -> mapping.typeCol();
            case "purpose" -> mapping.purposeCol();
            case "category" -> mapping.categoryCol();
            case "payment" -> mapping.paymentCol();
            case "note" -> mapping.noteCol();
            case "tag" -> mapping.tagCol();
            default -> null;
        };
    }

    private static String maskSampleCell(String value) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || DATE_OR_TIME.matcher(text).matches()
                || MONEY_TEXT.matcher(text).matches() || TYPE_WORDS.contains(text)) {
            return text;
        }
        int first = text.codePointAt(0);
        String prefix = new String(Character.toChars(first));
        if (text.codePointCount(0, text.length()) <= 2) {
            return prefix + "*";
        }
        int last = text.codePointBefore(text.length());
        return prefix + "***" + new String(Character.toChars(last));
    }

    private static String formatFileSize(long bytes) {
        if (bytes < 0) {
            return "大小未知";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.ROOT, "%.1f KB", kb);
        }
        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }

    private static String sourceLabel(BillSource source) {
        return switch (source) {
            case WECHAT -> "微信";
            case ALIPAY -> "支付宝";
            case OTHER -> "其他";
            case MANUAL -> "手动";
        };
    }

    private static String failureText(Result.Failure<?> failure) {
        String mapped = ErrorMessageMapper.map(failure);
        String detail = failure.message();
        if (detail == null || detail.isBlank() || mapped.equals(detail)) {
            return mapped;
        }
        return mapped + " " + detail;
    }

    private static String exceptionText(Throwable error) {
        String message = error == null ? null : error.getMessage();
        return message == null || message.isBlank()
                ? (error == null ? "未知错误" : error.getClass().getSimpleName()) : message;
    }

    private <T> void runOperation(Callable<T> task, Consumer<T> success, Consumer<Throwable> failure,
                                  boolean committingOperation) {
        if (busy || disposed) {
            return;
        }
        busy = true;
        commitInProgress = committingOperation;
        updateControls();
        try {
            executor.execute(() -> {
                try {
                    T value = task.call();
                    SwingUtilities.invokeLater(() -> completeOperation(() -> success.accept(value)));
                } catch (Throwable error) {
                    SwingUtilities.invokeLater(() -> completeOperation(() -> failure.accept(error)));
                }
            });
        } catch (RejectedExecutionException exception) {
            busy = false;
            commitInProgress = false;
            updateControls();
            failure.accept(exception);
        }
    }

    private <T> void submitSilent(Callable<T> task, Consumer<T> success, Consumer<Throwable> failure) {
        if (disposed) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    T value = task.call();
                    SwingUtilities.invokeLater(() -> {
                        if (!disposed) {
                            success.accept(value);
                        }
                    });
                } catch (Throwable error) {
                    SwingUtilities.invokeLater(() -> {
                        if (!disposed) {
                            failure.accept(error);
                        }
                    });
                }
            });
        } catch (RejectedExecutionException exception) {
            if (!disposed) {
                failure.accept(exception);
            }
        }
    }

    private void completeOperation(Runnable apply) {
        if (disposed) {
            return;
        }
        try {
            apply.run();
        } finally {
            busy = false;
            commitInProgress = false;
            updateControls();
            operationFinished.run();
        }
    }

    private void addEditorField(JPanel panel, int gridx, int gridy, String label, Component component) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = gridx;
        gbc.gridy = gridy;
        gbc.insets = new Insets(3, 4, 3, 8);
        gbc.anchor = GridBagConstraints.WEST;
        panel.add(new JLabel(label), gbc);
        gbc.gridx = gridx + 1;
        gbc.weightx = gridx == 2 ? 0.2 : 0.4;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        if (component instanceof javax.swing.JComponent swingComponent) {
            swingComponent.setPreferredSize(new Dimension(150, UiTokens.CONTROL_HEIGHT));
        }
        panel.add(component, gbc);
    }

    private static ExecutorService defaultExecutor() {
        AtomicInteger sequence = new AtomicInteger();
        return Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "starflow-import-ui-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    private static void requireEventDispatchThread() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("导入页必须在 EDT 上创建和更新。");
        }
    }

    private final class LocalFileDropHandler extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport support) {
            return !busy && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            try {
                Transferable transferable = support.getTransferable();
                @SuppressWarnings("unchecked")
                List<File> files = (List<File>) transferable.getTransferData(DataFlavor.javaFileListFlavor);
                if (files == null || files.isEmpty()) {
                    setFileError("拖入内容中没有本地文件。");
                    return false;
                }
                if (files.size() > 1) {
                    setFileError("一次只能导入一个 CSV 文件；已拒绝多文件拖入。");
                    return false;
                }
                return selectFile(files.getFirst().toPath());
            } catch (Exception exception) {
                setFileError("读取拖入文件失败：" + exceptionText(exception));
                return false;
            }
        }
    }

    private final class RowsTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"选择", "日期", "金额", "用途", "分类", "状态"};
        private List<ImportRowDraft> rows = List.of();

        private void setRows(List<ImportRowDraft> next) {
            rows = List.copyOf(next == null ? List.of() : next);
            fireTableDataChanged();
        }

        private ImportRowDraft rowAt(int index) {
            return index >= 0 && index < rows.size() ? rows.get(index) : null;
        }

        private int indexOf(String rowId) {
            for (int index = 0; index < rows.size(); index++) {
                if (rows.get(index).rowId().equals(rowId)) {
                    return index;
                }
            }
            return -1;
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 0 && !busy && session != null && !commitRequiresRepreview;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ImportRowDraft row = rowAt(rowIndex);
            if (row == null) {
                return "";
            }
            return switch (columnIndex) {
                case 0 -> row.selected();
                case 1 -> row.dateText();
                case 2 -> row.parsedAmountCent() > 0
                        ? Money.formatCent(row.parsedAmountCent()) : row.amountText();
                case 3 -> row.purpose();
                case 4 -> categoryLabel(row);
                case 5 -> statusLabel(row);
                default -> "";
            };
        }

        @Override
        public void setValueAt(Object value, int rowIndex, int columnIndex) {
            if (columnIndex == 0 && rowAt(rowIndex) != null) {
                requestSelectionChange(rowAt(rowIndex), Boolean.TRUE.equals(value));
            }
        }

        private String categoryLabel(ImportRowDraft row) {
            if (row.selectedCategoryId() == null) {
                return "待选择";
            }
            return categoryName(snapshotSource.get(), row.selectedCategoryId());
        }
    }

    private record MappingField(String key, String label, boolean required, String placeholder,
                                JComboBox<String> combo, JLabel status) {
    }
}
