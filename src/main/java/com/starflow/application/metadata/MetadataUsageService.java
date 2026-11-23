package com.starflow.application.metadata;

import java.util.UUID;

/** 删除影响预览和失效引用提醒的只读服务。 */
public interface MetadataUsageService {

    CategoryUsage categoryUsage(UUID categoryId);

    TagUsage tagUsage(UUID tagId);

    DisabledReferenceReport disabledReferenceReport();
}
