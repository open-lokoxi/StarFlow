package com.starflow.application.bill;

import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.Result;
import com.starflow.domain.model.Bill;

/** 手动账单的新增、编辑、删除和引用批量修改入口。 */
public interface BillService {

    Result<CommandSuccess<Bill>> create(CreateBillCommand command);

    Result<CommandSuccess<Bill>> update(UpdateBillCommand command);

    Result<CommandSuccess<Void>> delete(DeleteBillCommand command);

    Result<CommandSuccess<Void>> updateReferences(UpdateBillReferencesCommand command);
}
