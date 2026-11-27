package com.iris.model;

import java.time.OffsetDateTime;
import java.util.*;

public record AppMessage(String protocol, Direction direction, String raw, List<FieldNode> fields,
                         OffsetDateTime timestamp, String note) {
    public enum Direction {REQUEST, RESPONSE}

    public AppMessage(String protocol, Direction direction, String raw, List<FieldNode> fields, String note) {
        this(protocol, direction, raw, fields, null, note);
    }

    public AppMessage {
        fields = List.copyOf(fields);
    }
}
