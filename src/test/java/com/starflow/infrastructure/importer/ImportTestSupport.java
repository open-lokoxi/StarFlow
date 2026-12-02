package com.starflow.infrastructure.importer;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.starflow.application.importing.ImportService;
import com.starflow.application.importing.ImportSession;
import com.starflow.application.importing.ParsedCsvPreview;
import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillSource;
import com.starflow.domain.enums.BillType;
import com.starflow.domain.enums.CalendarMetric;
import com.starflow.domain.enums.CategoryScope;
import com.starflow.domain.enums.PaymentMethod;
import com.starflow.domain.enums.TimePrecision;
import com.starflow.domain.enums.ViewMode;
import com.starflow.domain.model.AppData;
import com.starflow.domain.model.AppSnapshot;
import com.starflow.domain.model.Bill;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.support.DomainFixtures;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

final class ImportTestSupport {
    static final Clock CLOCK = DomainFixtures.CLOCK;
    static final LocalDate TODAY = LocalDate.now(CLOCK);
    static final String WECHAT_HEADER =
            "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易分类,备注";

    private ImportTestSupport() {
    }

    static Category category(String name, CategoryScope scope, boolean enabled) {
        return new Category(UUID.randomUUID(), name, scope, null, "#777777", enabled, false,
                DomainFixtures.NOW, DomainFixtures.NOW);
    }

    static AppSnapshot snapshot(List<Category> categories, List<Bill> bills) {
        Category income = categories.stream()
                .filter(category -> category.enabled() && category.scope().supports(BillType.INCOME))
                .findFirst().orElseThrow();
        Category expense = categories.stream()
                .filter(category -> category.enabled() && category.scope().supports(BillType.EXPENSE))
                .findFirst().orElseThrow();
        Settings settings = new Settings(ViewMode.MONTH, TODAY, CalendarMetric.EXPENSE, null,
                List.of(), income.id(), expense.id());
        AppData data = new AppData(AppData.CURRENT_SCHEMA_VERSION, DomainFixtures.NOW, bills,
                categories, List.of(), List.of(), settings);
        return new AppSnapshot(3, data, CLOCK);
    }

    static Bill bill(Category category, BillType type, LocalDateTime occurredAt, long amountCent,
                     String purpose) {
        TimePrecision precision = occurredAt.toLocalTime().equals(java.time.LocalTime.MIDNIGHT)
                ? TimePrecision.DATE : TimePrecision.SECOND;
        return new Bill(UUID.randomUUID(), UUID.randomUUID(), amountCent, type, occurredAt,
                precision, purpose, category.id(), List.of(), PaymentMethod.WECHAT, "",
                BillSource.MANUAL, null, null, DomainFixtures.NOW, DomainFixtures.NOW);
    }

    static Path write(Path directory, String fileName, String content, Charset charset)
            throws IOException {
        Path file = directory.resolve(fileName);
        Files.writeString(file, content, charset);
        return file;
    }

    static Path writeUtf8(Path directory, String fileName, String content) throws IOException {
        return write(directory, fileName, content, StandardCharsets.UTF_8);
    }

    static String wechatCsv(String... dataRows) {
        StringBuilder builder = new StringBuilder()
                .append("微信支付账单明细,,,,,,,,,").append('\n')
                .append("微信昵称：[测试用户],,,,,,,,,").append('\n')
                .append("起始时间：[2026-11-01 00:00:00] 终止时间：[2026-11-30 23:59:59],,,,,,,,,")
                .append('\n')
                .append(",,,,,,,,,").append('\n')
                .append(WECHAT_HEADER).append('\n');
        for (String row : dataRows) {
            builder.append(row).append('\n');
        }
        return builder.toString();
    }

    static String wechatRow(String time, String type, String counterparty, String goods,
                            String incomeExpense, String amount, String payment, String category,
                            String note) {
        return String.join(",", time, "商户消费", counterparty, goods, incomeExpense, amount,
                payment, "支付成功", category, note);
    }

    static ParsedCsvPreview inspect(CsvImportService service, Path file, BillSource platform) {
        Result<ParsedCsvPreview> result = service.inspectFile(file, platform);
        Result.Success<ParsedCsvPreview> success = assertInstanceOf(Result.Success.class, result);
        return success.value();
    }

    static ImportSession preview(CsvImportService service, AppSnapshot snapshot, Path file,
                                 BillSource platform, boolean aiEnabled) {
        ParsedCsvPreview parsed = inspect(service, file, platform);
        Result<ImportSession> result = service.buildPreview(snapshot, parsed, parsed.detectedMapping(),
                aiEnabled);
        Result.Success<ImportSession> success = assertInstanceOf(Result.Success.class, result);
        return success.value();
    }

    static java.util.Optional<com.starflow.application.importing.ImportRowDraft> rowByNumber(
            ImportSession session, int rowNumber) {
        return session.rows().stream().filter(row -> row.rowNumber() == rowNumber).findFirst();
    }
}
