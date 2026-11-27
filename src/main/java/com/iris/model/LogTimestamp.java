package com.iris.model;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LogTimestamp {
    private static final Pattern TIMESTAMP = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:Z|[+-]\\d{2}:\\d{2})"
    );

    private LogTimestamp() {
    }

    public static OffsetDateTime first(String text) {
        if (text == null) {
            return null;
        }

        Matcher matcher = TIMESTAMP.matcher(text);
        while (matcher.find()) {
            try {
                return OffsetDateTime.parse(
                        matcher.group(),
                        DateTimeFormatter.ISO_OFFSET_DATE_TIME
                );
            } catch (DateTimeParseException ignored) {
                // Continue in case another timestamp in the same line is valid.
            }
        }
        return null;
    }
}
