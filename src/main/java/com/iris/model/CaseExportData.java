package com.iris.model;

public record CaseExportData(
        String stan,
        String fullName,
        String correlationId,
        String hpdhP37,
        String issuerDe37,
        AppOperation operation
) {
}