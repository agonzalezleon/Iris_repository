package com.iris.extractor;

import com.iris.evidence.TransactionEvidence;
import java.util.List;

public record ExtractionResult(List<TransactionEvidence> transactions, ExtractionSummary summary) {
    public ExtractionResult { transactions = List.copyOf(transactions); }
}
