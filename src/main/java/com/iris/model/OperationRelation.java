package com.iris.model;

public record OperationRelation(
        String originalOperationId,
        String relatedOperationId,
        Type type
) {

    public enum Type {
        VOID,
        REVERSAL,
        RETRANSMISSION,
        LAST_TRANSACTION_INQUIRY
    }
}