package com.iris.extractor;

import com.iris.evidence.SourceRange;
import com.iris.evidence.TransactionEvidence;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;

/**
 * Nivel 1 Mastercard.
 * Delimita el bloque CONTIGUO desde la primera hasta la última línea que lleva la correlationId.
 * Así preserva también eventos intermedios sin correlationId (por ejemplo Trace Output/Input),
 * pero no los asigna por proximidad fuera de esos límites.
 */
public final class MastercardTransactionLogExtractor implements TransactionLogExtractor {
    private static final Pattern BRACKET = Pattern.compile("\\[([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})]");
    private static final Pattern JSON = Pattern.compile("\\\"correlationId\\\"\\s*:\\s*\\\"([0-9a-fA-F-]{36})\\\"");

    @Override
    public ExtractionResult extract(Path file, AtomicBoolean cancelled) throws IOException {
        Map<String, Marker> markers = new LinkedHashMap<>();
        long lineNo = 0, offset = 0;
        int unassigned = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file.toFile()), StandardCharsets.UTF_8), 256 * 1024)) {
            String line;
            while ((line = r.readLine()) != null) {
                if (cancelled.get()) return new ExtractionResult(List.of(), new ExtractionSummary(lineNo, 0, 0, 0));
                lineNo++;
                long start = offset;
                offset += (line + System.lineSeparator()).getBytes(StandardCharsets.UTF_8).length;
                String id = id(line);
                if (id == null) {
                    unassigned++;
                    continue;
                }
                markers.computeIfAbsent(id, k -> new Marker(file, id)).touch(lineNo, start, offset);
            }
        }
        List<TransactionEvidence> tx = markers.values().stream().map(Marker::finish).toList();
        return new ExtractionResult(tx, new ExtractionSummary(lineNo, tx.size(), unassigned, overlaps(tx)));
    }

    private static String id(String line) {
        Matcher m = BRACKET.matcher(line);
        if (m.find()) return m.group(1);
        m = JSON.matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private static int overlaps(List<TransactionEvidence> all) {
        int n = 0;
        for (int i = 0; i < all.size(); i++)
            for (int j = i + 1; j < all.size(); j++) {
                var a = all.get(i).source();
                var b = all.get(j).source();
                if (a.startLine() <= b.endLine() && b.startLine() <= a.endLine()) n++;
            }
        return n;
    }

    private static final class Marker {
        final Path file;
        final String id;
        long firstLine = -1, lastLine, firstOffset, lastOffset;

        Marker(Path f, String id) {
            file = f;
            this.id = id;
        }

        void touch(long line, long from, long to) {
            if (firstLine < 0) {
                firstLine = line;
                firstOffset = from;
            }
            lastLine = line;
            lastOffset = to;
        }

        TransactionEvidence finish() {
            return new TransactionEvidence("MASTERCARD", id, new SourceRange(file, firstOffset, lastOffset, firstLine, lastLine), true);
        }
    }
}
