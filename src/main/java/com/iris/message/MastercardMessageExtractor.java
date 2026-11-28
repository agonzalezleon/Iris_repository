package com.iris.message;

import com.iris.evidence.SourceRange;
import com.iris.model.LogTimestamp;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MastercardMessageExtractor {

    // correlationId entre corchetes.
    private static final Pattern CID_BRACKET =
            Pattern.compile(
                    "\\[([0-9a-fA-F-]{36})]"
            );

    // correlationId dentro de JSON.
    private static final Pattern CID_JSON =
            Pattern.compile(
                    "\\\"correlationId\\\"\\s*:\\s*\\\"([0-9a-fA-F-]{36})\\\""
            );

    // correlationId publicado como texto.
    private static final Pattern CID_TEXT =
            Pattern.compile(
                    "correlationId[=\\\"]+([0-9a-fA-F-]{36})",
                    Pattern.CASE_INSENSITIVE
            );

    // RAW publicado posteriormente por el flujo.
    private static final Pattern RAW_TRACE =
            Pattern.compile(
                    "\\\"rawTrace\\\"\\s*:\\s*\\\"([0-9A-Fa-f ]+)\\\""
            );

    // Formato:
    // Hex:[01 CE F0 F1 ...]
    private static final Pattern HEX_BRACKET =
            Pattern.compile(
                    "Hex:\\[([^]]+)]"
            );

    // Formato:
    // | Hex 01 CE F0 F1 ... | Bytes: 464
    private static final Pattern HEX_BYTES =
            Pattern.compile(
                    "\\|\\s*Hex\\s+([0-9A-Fa-f ]+?)\\s*\\|\\s*Bytes:",
                    Pattern.CASE_INSENSITIVE
            );

    // Variante sin pipe inicial.
    private static final Pattern HEX_BYTES_NO_PIPE =
            Pattern.compile(
                    "Hex\\s+([0-9A-Fa-f ]+?)\\s*\\|\\s*Bytes:",
                    Pattern.CASE_INSENSITIVE
            );

    public Map<String, MessageExtraction> extract(
            Path file
    ) throws IOException {

        return extract(
                file,
                new AtomicBoolean(false)
        );
    }

    public Map<String, MessageExtraction> extract(
            Path file,
            AtomicBoolean cancelled
    ) throws IOException {

        List<Line> lines =
                read(file, cancelled);

        Map<String, List<ExtractedMessage>> requests =
                new LinkedHashMap<>();

        Map<String, List<ExtractedMessage>> responses =
                new LinkedHashMap<>();

        Map<String, List<String>> warnings =
                new LinkedHashMap<>();

        // Índice fuerte:
        // RAW exacto publicado por el flujo -> correlationId.
        Map<String, String> cidByRawTrace =
                new LinkedHashMap<>();

        // correlationIds transaccionales encontradas.
        LinkedHashSet<String> transactionCids =
                new LinkedHashSet<>();

        // PASADA 1
        //
        // Reunimos correlationIds conocidas y construimos
        // el índice RAW exacto -> correlationId.
        for (Line line : lines) {

            if (cancelled.get()) {
                return Map.of();
            }

            String cid =
                    correlationId(
                            line.text
                    );

            if (cid != null) {

                transactionCids.add(
                        cid
                );
            }

            String rawTrace =
                    value(
                            RAW_TRACE,
                            line.text
                    );

            if (
                    rawTrace != null
                            &&
                            cid != null
            ) {

                cidByRawTrace.put(
                        compactHex(
                                rawTrace
                        ),
                        cid
                );
            }
        }

        // PASADA 2
        //
        // Mastercard:
        //
        // Trace Input  <-- = REQUEST
        // Trace Output --> = RESPONSE
        //
        // No asociamos una trama únicamente por cercanía.
        for (Line line : lines) {

            if (cancelled.get()) {
                return Map.of();
            }

            boolean traceInput =
                    line.text.contains(
                            "Trace Input <--"
                    );

            boolean traceOutput =
                    line.text.contains(
                            "Trace Output -->"
                    );

            if (
                    !traceInput
                            &&
                            !traceOutput
            ) {

                continue;
            }

            String hex =
                    extractHex(
                            line.text
                    );

// En Mastercard el marcador Trace Input / Trace Output
// y el RAW Hex pueden venir en líneas diferentes.
//
// Si el Hex no está en la misma línea, buscamos el bloque
// inmediatamente posterior sin atravesar otro Trace.
            if (hex == null) {

                int currentIndex =
                        lines.indexOf(line);

                hex =
                        findHexAfterTrace(
                                lines,
                                currentIndex
                        );
            }

            if (hex == null) {

                String cid =
                        correlationId(
                                line.text
                        );

                if (cid != null) {

                    warnings
                            .computeIfAbsent(
                                    cid,
                                    ignored ->
                                            new ArrayList<>()
                            )
                            .add(
                                    "Trace Mastercard encontrado sin RAW hexadecimal extraíble en línea "
                                            + line.lineNo
                            );
                }

                continue;
            }

            String normalizedRaw =
                    compactHex(
                            hex
                    );

            // Primera opción:
            // correlationId directamente presente en la línea.
            String cid =
                    correlationId(
                            line.text
                    );

            ExtractedMessage.Association association =
                    ExtractedMessage.Association.DIRECT;

            String note;

            if (cid != null) {

                note =
                        traceInput
                                ? "Trace Input Mastercard con correlationId directa"
                                : "Trace Output Mastercard con correlationId directa";

            } else {

                // Segunda opción:
                // mismo RAW publicado por el flujo
                // con una correlationId conocida.
                cid =
                        cidByRawTrace.get(
                                normalizedRaw
                        );

                if (cid != null) {

                    association =
                            ExtractedMessage.Association.DIRECT;

                    note =
                            traceInput
                                    ? "Trace Input Mastercard asociado por rawTrace exacto"
                                    : "Trace Output Mastercard asociado por rawTrace exacto";

                } else {

                    // No inventamos asociación por proximidad.
                    warnings
                            .computeIfAbsent(
                                    "__UNRESOLVED__",
                                    ignored ->
                                            new ArrayList<>()
                            )
                            .add(
                                    (
                                            traceInput
                                                    ? "Mastercard Request"
                                                    : "Mastercard Response"
                                    )
                                            + " encontrado en línea "
                                            + line.lineNo
                                            + " pero sin correlationId segura"
                            );

                    continue;
                }
            }

            transactionCids.add(
                    cid
            );

            if (traceInput) {

                // REQUEST Mastercard.
                add(
                        requests,
                        cid,
                        msg(
                                file,
                                cid,
                                ExtractedMessage.Direction.REQUEST,
                                hex,
                                line,
                                association,
                                note
                        )
                );

            } else {

                // RESPONSE Mastercard.
                //
                // También incluye respuestas de error.
                // Si el mensaje corresponde a MTI 0190 o
                // contiene DE39 = 30, esa interpretación
                // corresponde a MastercardDecoder.
                add(
                        responses,
                        cid,
                        msg(
                                file,
                                cid,
                                ExtractedMessage.Direction.RESPONSE,
                                hex,
                                line,
                                association,
                                note
                        )
                );
            }
        }

        // RESULTADO
        //
        // Conservamos correlationIds conocidas por cualquier
        // parte del flujo.
        LinkedHashSet<String> ids =
                new LinkedHashSet<>();

        ids.addAll(
                transactionCids
        );

        ids.addAll(
                requests.keySet()
        );

        ids.addAll(
                responses.keySet()
        );

        Map<String, MessageExtraction> out =
                new LinkedHashMap<>();

        for (String id : ids) {

            out.put(
                    id,
                    new MessageExtraction(
                            id,

                            requests.getOrDefault(
                                    id,
                                    List.of()
                            ),

                            responses.getOrDefault(
                                    id,
                                    List.of()
                            ),

                            warnings.getOrDefault(
                                    id,
                                    List.of()
                            )
                    )
            );
        }

        return out;
    }

    // Busca el RAW físico asociado a un Trace Mastercard.
//
// Solo avanza dentro del bloque inmediato del Trace.
// Si aparece otro Trace antes del Hex, se detiene
// para no asociar una trama diferente.
    private static String findHexAfterTrace(
            List<Line> lines,
            int traceIndex
    ) {

        for (
                int i = traceIndex + 1;
                i < lines.size();
                i++
        ) {

            String text =
                    lines.get(i).text;

            // Nunca atravesar el inicio de otra trama.
            if (
                    text.contains("Trace Input <--")
                            ||
                            text.contains("Trace Output -->")
            ) {

                return null;
            }

            String hex =
                    extractHex(
                            text
                    );

            if (hex != null) {
                return hex;
            }
        }

        return null;
    }


    // Extrae el RAW soportando las variantes
    // observadas en los logs.
    private static String extractHex(
            String text
    ) {

        String extracted =
                value(
                        HEX_BRACKET,
                        text
                );

        if (extracted != null) {
            return extracted;
        }

        extracted =
                value(
                        HEX_BYTES,
                        text
                );

        if (extracted != null) {
            return extracted;
        }

        return value(
                HEX_BYTES_NO_PIPE,
                text
        );
    }

    // Construye el mismo modelo ExtractedMessage
    // que actualmente utiliza Visa.
    private static ExtractedMessage msg(
            Path file,
            String cid,
            ExtractedMessage.Direction direction,
            String hex,
            Line line,
            ExtractedMessage.Association association,
            String note
    ) {

        return new ExtractedMessage(
                cid
                        + "-"
                        + direction
                        + "-"
                        + line.lineNo,

                cid,

                "MASTERCARD",

                direction,

                // Conservamos el RAW completo.
                // Únicamente normalizamos espacios.
                hex
                        .replaceAll(
                                "\\s+",
                                " "
                        )
                        .trim(),

                new SourceRange(
                        file,
                        line.start,
                        line.end,
                        line.lineNo,
                        line.lineNo
                ),

                association,
                LogTimestamp.first(line.text),
                note
        );
    }

    private static void add(
            Map<String, List<ExtractedMessage>> map,
            String key,
            ExtractedMessage message
    ) {

        map
                .computeIfAbsent(
                        key,
                        ignored ->
                                new ArrayList<>()
                )
                .add(
                        message
                );
    }

    // Busca correlationId usando las tres formas
    // soportadas por el log Mastercard.
    private static String correlationId(
            String text
    ) {

        String cid =
                value(
                        CID_BRACKET,
                        text
                );

        if (cid != null) {
            return cid;
        }

        cid =
                value(
                        CID_JSON,
                        text
                );

        if (cid != null) {
            return cid;
        }

        return value(
                CID_TEXT,
                text
        );
    }

    private static String value(
            Pattern pattern,
            String text
    ) {

        Matcher matcher =
                pattern.matcher(
                        text
                );

        return matcher.find()
                ? matcher.group(1)
                : null;
    }

    // Normalización usada solamente para comparar RAW.
    //
    // El RAW almacenado en ExtractedMessage conserva
    // sus bytes completos.
    private static String compactHex(
            String hex
    ) {

        return hex
                .replaceAll(
                        "\\s+",
                        ""
                )
                .toUpperCase(
                        Locale.ROOT
                );
    }

    // Lee el log conservando línea y offsets,
    // igual que el flujo existente.
    private static List<Line> read(
            Path path,
            AtomicBoolean cancelled
    ) throws IOException {

        List<Line> result =
                new ArrayList<>();

        long lineNumber = 0;
        long offset = 0;

        try (
                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        new FileInputStream(
                                                path.toFile()
                                        ),
                                        StandardCharsets.UTF_8
                                ),
                                256 * 1024
                        )
        ) {

            String text;

            while (
                    (text = reader.readLine())
                            != null
            ) {

                if (cancelled.get()) {
                    return List.of();
                }

                lineNumber++;

                long start =
                        offset;

                offset +=
                        (
                                text
                                        +
                                        System.lineSeparator()
                        )
                                .getBytes(
                                        StandardCharsets.UTF_8
                                )
                                .length;

                result.add(
                        new Line(
                                lineNumber,
                                start,
                                offset,
                                text
                        )
                );
            }
        }

        return result;
    }

    private record Line(
            long lineNo,
            long start,
            long end,
            String text
    ) {}
}