package com.starflow.application.metadata;

import com.starflow.application.result.CommandSuccess;
import com.starflow.application.result.Result;
import com.starflow.domain.model.Category;
import com.starflow.domain.model.Settings;
import com.starflow.domain.model.Tag;

/** 分类、标签及默认分类设置的写业务入口。 */
public interface MetadataService {

    Result<CommandSuccess<Category>> createCategory(CreateCategoryCommand command);

    Result<CommandSuccess<Category>> updateCategory(UpdateCategoryCommand command);

    Result<CommandSuccess<Category>> setCategoryEnabled(SetCategoryEnabledCommand command);

    Result<CommandSuccess<Void>> deleteCategory(DeleteCategoryCommand command);

    Result<CommandSuccess<Tag>> createTag(CreateTagCommand command);

    Result<CommandSuccess<Tag>> updateTag(UpdateTagCommand command);

    Result<CommandSuccess<Tag>> setTagEnabled(SetTagEnabledCommand command);

    Result<CommandSuccess<Void>> deleteTag(DeleteTagCommand command);

    Result<CommandSuccess<Settings>> setDefaultCategories(SetDefaultCategoriesCommand command);
}
