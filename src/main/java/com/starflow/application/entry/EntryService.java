package com.starflow.application.entry;

import com.starflow.application.result.Result;
import com.starflow.domain.enums.BillType;

/**
 * 记一笔页面依赖的服务端口。页面只依赖该接口，具体业务实现可以替换而不改 UI。
 */
public interface EntryService {
    Result<EntrySubmission> submit(EntryDraft draft);

    record EntryDraft(
            BillType type,
            String amount,
            String date,
            String time,
            String purpose,
            String paymentMethod,
            String note) {
        public EntryDraft {
            java.util.Objects.requireNonNull(type, "type");
            amount = amount == null ? "" : amount;
            date = date == null ? "" : date;
            time = time == null ? "" : time;
            purpose = purpose == null ? "" : purpose;
            paymentMethod = paymentMethod == null ? "" : paymentMethod;
            note = note == null ? "" : note;
        }
    }

    record EntrySubmission(String billId) {
    }
}
