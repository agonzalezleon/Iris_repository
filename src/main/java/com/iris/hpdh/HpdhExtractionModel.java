package com.iris.hpdh;

import java.time.OffsetDateTime;
import java.util.List;

public final class HpdhExtractionModel {
    private HpdhExtractionModel() {}

    public enum Direction { REQUEST, RESPONSE }
    public enum Confidence { DIRECT_CORRELATION_ID, SAME_FLOW, CONTROL_MATCH, UNRESOLVED }

    public record LogEvent(long lineNumber, String correlationId, String messageId,
                           String stan, String terminal, String rrn, String text) {}

    public record WireMessage(Direction direction, String correlationId, String rawHex,
                              long lineNumber, Confidence confidence, OffsetDateTime timestamp,
                              String sourcePattern) {}

    public record Transaction(String correlationId, List<LogEvent> events,
                              List<WireMessage> requests, List<WireMessage> responses,
                              List<String> diagnostics) {
        public Transaction {
            events = List.copyOf(events);
            requests = List.copyOf(requests);
            responses = List.copyOf(responses);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}
