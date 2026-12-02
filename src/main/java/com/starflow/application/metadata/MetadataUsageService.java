package com.starflow.application.metadata;

import java.util.Map;
import java.util.UUID;

/** 删除影响预览、失效引用提醒与选择器使用频次的只读服务。 */
public interface MetadataUsageService {

    CategoryUsage categoryUsage(UUID categoryId);

    TagUsage tagUsage(UUID tagId);

    DisabledReferenceReport disabledReferenceReport();

    /** 未被引用的项可省略，调用方按 0 处理。 */
    Map<UUID, Integer> allCategoryUsageCounts();

    /** 未被引用的项可省略，调用方按 0 处理。 */
    Map<UUID, Integer> allTagUsageCounts();
}