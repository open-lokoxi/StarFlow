package com.starflow.application.importing;

public record ImportColumnMapping(
        String dateCol,
        String amountCol,
        String typeCol,
        String purposeCol,
        String categoryCol,
        String paymentCol,
        String noteCol,
        String tagCol) {
    public boolean hasAllRequiredColumns() {
        return present(dateCol) && present(amountCol) && present(typeCol);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
