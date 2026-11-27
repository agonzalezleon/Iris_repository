package com.iris.model;

import java.util.*;

public record AppOperation(String id, String correlationId, String de11, String rrn, String terminal,
                           List<AppMessage> messages, String evidenceHpdh, String evidenceIssuer,
                           String evidenceMark1, List<String> diagnostics) {
    public AppOperation {
        messages = List.copyOf(messages);
        diagnostics = List.copyOf(diagnostics);
    }

    public String toString() {
        return de11 + " · " + correlationId.substring(0, 8);
    }
}
