package com.iris.model;

import java.util.*;

public record AppMessage(String protocol, Direction direction, String raw, List<FieldNode> fields, String note) {
    public enum Direction {REQUEST, RESPONSE}

    public AppMessage {
        fields = List.copyOf(fields);
    }
}
