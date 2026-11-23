package com.iris.message;

import java.util.List;

public record MessageExtraction(String correlationId, List<ExtractedMessage> requests,
                                List<ExtractedMessage> responses, List<String> warnings) {
    public MessageExtraction {
        requests = List.copyOf(requests);
        responses = List.copyOf(responses);
        warnings = List.copyOf(warnings);
    }
}
