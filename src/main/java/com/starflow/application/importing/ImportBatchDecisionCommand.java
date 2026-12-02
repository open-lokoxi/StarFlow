package com.starflow.application.importing;

import java.util.UUID;

public record ImportBatchDecisionCommand(ImportBatchDecisionType type, UUID targetCategoryId) {
}
