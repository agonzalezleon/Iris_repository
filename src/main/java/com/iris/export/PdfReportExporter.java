package com.iris.export;

import com.iris.model.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;


public final class PdfReportExporter {

    private PdfReportExporter() {
    }


    /*
     * =========================================================
     * API
     * =========================================================
     */

    public static void exportComplete(
            Path output,
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) throws IOException {

        export(
                output,
                operations,
                relations
        );
    }
    private static void export(
            Path output,
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) throws IOException {

        if (output == null) {

            throw new IllegalArgumentException(
                    "La ruta de salida es obligatoria."
            );
        }


        if (
                operations == null
                        ||
                        operations.isEmpty()
        ) {

            throw new IllegalArgumentException(
                    "No hay casos seleccionados para exportar."
            );
        }


        List<CaseExportData> cases =
                new ArrayList<>();


        for (AppOperation operation : operations) {

            CaseExportData caseData =
                    CaseExportDataBuilder.build(
                            operation
                    );

            if (
                    caseData != null
                            &&
                            isRetransmission(
                                    operation.id(),
                                    relations
                            )
            ) {

                caseData =
                        new CaseExportData(
                                caseData.stan(),
                                "Retransmisión · "
                                        + caseData.fullName(),
                                caseData.correlationId(),
                                caseData.hpdhP37(),
                                caseData.issuerDe37(),
                                caseData.operation()
                        );
            }

            if (caseData != null) {

                cases.add(
                        caseData
                );
            }
        }


        if (cases.isEmpty()) {

            throw new IllegalArgumentException(
                    "No fue posible construir datos para exportación."
            );
        }


        Report report =
                new Report();


        /*
         * =====================================================
         * PORTADA / CABECERA
         * =====================================================
         */

        report.title("Evidencia detallada de casos");


        report.text(
                "Generado: "
                        + LocalDateTime.now()
                        .format(
                                DateTimeFormatter.ofPattern(
                                        "yyyy-MM-dd HH:mm:ss"
                                )
                        )
        );


        report.text(
                "Casos incluidos: "
                        + cases.size()
        );


        report.space();


        /*
         * =====================================================
         * TABLA RESUMEN
         * =====================================================
         */

        report.heading(
                "Resumen de casos"
        );


        report.summaryTable(
                cases
        );


        report.pageBreak();


        /*
         * =====================================================
         * DETALLE
         * =====================================================
         */

        int number =
                1;


        for (CaseExportData caseData : cases) {

            AppOperation operation =
                    caseData.operation();


            report.heading(
                    "Caso "
                            + number
                            + " - STAN "
                            + safe(
                            caseData.stan()
                    )
            );


            report.keyValue(
                    "Nombre",
                    caseData.fullName()
            );


            report.keyValue(
                    "CorrelationId",
                    caseData.correlationId()
            );


            report.keyValue(
                    "P37 HPDH Response",
                    caseData.hpdhP37()
            );


            report.keyValue(
                    "DE37 Issuer Request",
                    caseData.issuerDe37()
            );


            report.space();


            addMessage(
                    report,
                    operation,
                    "HPDH",
                    AppMessage.Direction.REQUEST,
                    "Request HPDH"
            );


            addIssuerMessage(
                    report,
                    operation,
                    AppMessage.Direction.REQUEST
            );

            addIssuerMessage(
                    report,
                    operation,
                    AppMessage.Direction.RESPONSE
            );

            addMessage(
                    report,
                    operation,
                    "HPDH",
                    AppMessage.Direction.RESPONSE,
                    "Response HPDH"
            );


            /*
             * =============================================
             * EVIDENCIA
             * =============================================
             */

            report.subHeading(
                    "Evidencia Channel"
            );


            if (
                    operation.evidenceHpdh() == null
                            ||
                            operation.evidenceHpdh().isBlank()
            ) {

                report.text(
                        "No hay evidencia HPDH disponible."
                );

            } else {

                report.monoBlock(
                        operation.evidenceHpdh()
                );
            }

            report.space();

            report.subHeading("Evidencia Mark1");

            if (
                    operation.evidenceMark1() == null
                            ||
                            operation.evidenceMark1().isBlank()
            ) {

                report.text(
                        "No hay evidencia Mark1 disponible."
                );

            } else {

                report.monoBlock(
                        operation.evidenceMark1()
                );
            }

            report.space();


            report.subHeading(
                    "Evidencia Issuer - "
                            + issuerName(operation)
            );


            if (
                    operation.evidenceIssuer() == null
                            ||
                            operation.evidenceIssuer().isBlank()
            ) {

                report.text(
                        "No hay evidencia del issuer disponible."
                );

            } else {

                report.monoBlock(
                        operation.evidenceIssuer()
                );
            }


            if (
                    operation.diagnostics() != null
                            &&
                            !operation.diagnostics().isEmpty()
            ) {

                report.space();

                report.subHeading(
                        "Diagnóstico"
                );


                for (String diagnostic : operation.diagnostics()) {

                    report.text(
                            "- " + diagnostic
                    );
                }
            }


            number++;


            if (number <= cases.size()) {

                report.pageBreak();
            }
        }


        /*
         * =====================================================
         * CREAR PDF
         * =====================================================
         */

        SimplePdfWriter.write(
                output,
                report.pages()
        );
    }


    private static boolean isRetransmission(
            String operationId,
            List<OperationRelation> relations
    ) {

        if (
                operationId == null
                        ||
                        relations == null
        ) {

            return false;
        }

        for (OperationRelation relation : relations) {

            if (
                    relation.type()
                            == OperationRelation.Type.RETRANSMISSION
                            &&
                            operationId.equals(
                                    relation.relatedOperationId()
                            )
            ) {

                return true;
            }
        }

        return false;
    }


    private static String issuerName(
            AppOperation operation
    ) {

        if (operation == null) {
            return "Issuer";
        }

        return operation.messages()
                .stream()
                .map(AppMessage::protocol)
                .filter(protocol ->
                        protocol != null
                                && !protocol.equalsIgnoreCase("HPDH")
                )
                .findFirst()
                .map(protocol ->
                        switch (protocol.toUpperCase(Locale.ROOT)) {
                            case "VISA" -> "Visa";
                            case "MASTERCARD" -> "Mastercard";
                            default -> protocol;
                        }
                )
                .orElse("Issuer");
    }

    private static void addIssuerMessage(
            Report report,
            AppOperation operation,
            AppMessage.Direction direction
    ) {

        if (operation == null) {
            return;
        }

        AppMessage message =
                operation.messages()
                        .stream()
                        .filter(
                                candidate ->
                                        !"HPDH".equals(
                                                candidate.protocol()
                                        )
                                                &&
                                                direction
                                                        == candidate.direction()
                        )
                        .findFirst()
                        .orElse(null);

        if (message == null) {

            report.subHeading(
                    direction == AppMessage.Direction.REQUEST
                            ? "Request Issuer"
                            : "Response Issuer"
            );

            report.text(
                    direction == AppMessage.Direction.RESPONSE
                            ? "Respuesta no encontrada en los datos cargados."
                            : "Mensaje no encontrado en los datos cargados."
            );

            report.space();

            return;
        }

        String issuerName =
                switch (
                        message.protocol()
                                .toUpperCase(
                                        Locale.ROOT
                                )
                        ) {

                    case "VISA" ->
                            "Visa";

                    case "MASTERCARD" ->
                            "Mastercard";

                    default ->
                            message.protocol();
                };

        addMessage(
                report,
                operation,
                message.protocol(),
                direction,
                (direction == AppMessage.Direction.REQUEST
                        ? "Request Issuer - "
                        : "Response Issuer - ")
                        + issuerName
        );
    }

    /*
     * =========================================================
     * AGREGAR MENSAJE
     * =========================================================
     */

    private static void addMessage(
            Report report,
            AppOperation operation,
            String protocol,
            AppMessage.Direction direction,
            String title
    ) {

        report.subHeading(
                title
        );


        AppMessage message =
                findMessage(
                        operation,
                        protocol,
                        direction
                );


        if (message == null) {

            report.text(
                    direction
                            == AppMessage.Direction.RESPONSE
                            ? "Respuesta no encontrada en los datos cargados."
                            : "Mensaje no encontrado en los datos cargados."
            );

            report.space();

            return;
        }


        report.text(
                "Origen: "
                        + safe(
                        message.note()
                )
        );


        report.text(
                "RAW:"
        );


        String raw = safe(message.raw());
        if (
                "VISA".equalsIgnoreCase(protocol)
                        || "MASTERCARD".equalsIgnoreCase(protocol)
        ) {
            report.hexBlock(raw);
        } else {
            report.monoBlock(raw);
        }


        report.text(
                "Desglose:"
        );


        for (FieldNode field : message.fields()) {

            addField(
                    report,
                    field,
                    0
            );
        }


        report.space();
    }


    /*
     * =========================================================
     * FIELD NODE
     * =========================================================
     */

    private static void addField(
            Report report,
            FieldNode field,
            int level
    ) {

        if (field == null) {
            return;
        }


        StringBuilder prefix =
                new StringBuilder();


        for (
                int i = 0;
                i < level;
                i++
        ) {

            prefix.append(
                    "    "
            );
        }


        StringBuilder line =
                new StringBuilder(
                        prefix
                );


        if (
                field.id() != null
                        &&
                        !field.id().isBlank()
        ) {

            line.append(
                    field.id()
            );
        }


        if (
                field.name() != null
                        &&
                        !field.name().isBlank()
        ) {

            if (
                    field.id() != null
                            &&
                            !field.id().isBlank()
            ) {

                line.append(
                        " - "
                );
            }


            line.append(
                    field.name()
            );
        }


        if (
                field.value() != null
                        &&
                        !field.value().isBlank()
        ) {

            line.append(
                    " = "
            );

            line.append(
                    field.value()
            );
        }


        report.mono(
                line.toString()
        );


        for (FieldNode child : field.children()) {

            addField(
                    report,
                    child,
                    level + 1
            );
        }
    }


    /*
     * =========================================================
     * BUSCAR MENSAJE
     * =========================================================
     */

    private static AppMessage findMessage(
            AppOperation operation,
            String protocol,
            AppMessage.Direction direction
    ) {

        if (operation == null) {
            return null;
        }


        return operation
                .messages()
                .stream()
                .filter(
                        message ->
                                protocol.equals(
                                        message.protocol()
                                )
                                        &&
                                        direction
                                                == message.direction()
                )
                .findFirst()
                .orElse(null);
    }


    private static String safe(
            String value
    ) {

        return value == null
                ? ""
                : value;
    }


    /*
     * =========================================================
     * MODELO INTERNO DEL REPORTE
     * =========================================================
     */

    private static final class Report {

        private static final int MAX_LINES =
                48;

        private static final int TEXT_WRAP =
                92;

        private static final int MONO_WRAP =
                110;

        private final List<List<PrintLine>> pages =
                new ArrayList<>();


        private List<PrintLine> current =
                new ArrayList<>();


        private Report() {

            pages.add(
                    current
            );
        }


        List<List<PrintLine>> pages() {

            return pages;
        }


        void title(
                String text
        ) {

            ensure(
                    3
            );

            current.add(
                    new PrintLine(
                            text,
                            FontType.BOLD,
                            16
                    )
            );

            current.add(
                    new PrintLine(
                            "",
                            FontType.NORMAL,
                            10
                    )
            );
        }


        void heading(
                String text
        ) {

            ensure(
                    3
            );

            current.add(
                    new PrintLine(
                            text,
                            FontType.BOLD,
                            13
                    )
            );

            current.add(
                    new PrintLine(
                            "",
                            FontType.NORMAL,
                            10
                    )
            );
        }


        void subHeading(
                String text
        ) {

            ensure(
                    2
            );

            current.add(
                    new PrintLine(
                            text,
                            FontType.BOLD,
                            11
                    )
            );
        }


        void keyValue(
                String key,
                String value
        ) {

            text(
                    key
                            + ": "
                            + safe(value)
            );
        }


        void text(
                String text
        ) {

            addWrapped(
                    text,
                    FontType.NORMAL,
                    9,
                    TEXT_WRAP
            );
        }


        void mono(
                String text
        ) {

            addWrapped(
                    text,
                    FontType.MONO,
                    7,
                    MONO_WRAP
            );
        }


        void monoBlock(
                String text
        ) {

            if (text == null) {
                return;
            }


            String[] lines =
                    text.split(
                            "\\R",
                            -1
                    );


            for (String line : lines) {

                        mono(line);
            }
        }

        void hexBlock(String raw) {
            if (raw == null || raw.isBlank()) {
                monoBlock(raw);
                return;
            }

            String compact = raw.replaceAll("\\s+", "");
            if (!compact.matches("[0-9a-fA-F]+") || compact.length() % 2 != 0) {
                monoBlock(raw);
                return;
            }

            StringBuilder line = new StringBuilder();
            for (int i = 0; i < compact.length(); i += 2) {
                String byteValue = compact.substring(i, i + 2);
                int addedLength = byteValue.length() + (line.isEmpty() ? 0 : 1);
                if (line.length() + addedLength > MONO_WRAP) {
                    mono(line.toString());
                    line.setLength(0);
                }

                if (!line.isEmpty()) {
                    line.append(' ');
                }
                line.append(byteValue);
            }

            if (!line.isEmpty()) {
                mono(line.toString());
            }
        }


        void space() {

            ensure(
                    1
            );

            current.add(
                    new PrintLine(
                            "",
                            FontType.NORMAL,
                            9
                    )
            );
        }


        void pageBreak() {

            if (current.isEmpty()) {
                return;
            }


            current =
                    new ArrayList<>();


            pages.add(
                    current
            );
        }


        /*
         * =====================================================
         * TABLA RESUMEN
         * =====================================================
         */

        void summaryTable(
                List<CaseExportData> cases
        ) {

            int numberWidth = 4;
            int stanWidth = 8;
            int nameWidth = 100;
            int correlationWidth = 38;
            int hpdhWidth = 14;
            int visaWidth = 18;


            // Encabezado
            tableLine(
                    pad(
                            "N",
                            numberWidth
                    )
                            + " | "
                            + pad(
                            "STAN",
                            stanWidth
                    )
                            + " | "
                            + pad(
                            "Nombre completo",
                            nameWidth
                    )
                            + " | "
                            + pad(
                            "CorrelationId",
                            correlationWidth
                    )
                            + " | "
                            + pad(
                            "P37 HPDH Resp.",
                            hpdhWidth
                    )
                            + " | "
                            + pad(
                            "DE37 Issuer Req.",
                            visaWidth
                    ),
                    true
            );


            // Separador
            tableLine(
                    repeat(
                            "-",
                            numberWidth
                    )
                            + "-+-"
                            + repeat(
                            "-",
                            stanWidth
                    )
                            + "-+-"
                            + repeat(
                            "-",
                            nameWidth
                    )
                            + "-+-"
                            + repeat(
                            "-",
                            correlationWidth
                    )
                            + "-+-"
                            + repeat(
                            "-",
                            hpdhWidth
                    )
                            + "-+-"
                            + repeat(
                            "-",
                            visaWidth
                    ),
                    false
            );


            int recordNumber = 1;


            // Registros
            for (CaseExportData data : cases) {

                List<String> names =
                        wrapFixed(
                                safe(
                                        data.fullName()
                                ),
                                nameWidth
                        );


                int rows =
                        Math.max(
                                1,
                                names.size()
                        );


                for (
                        int row = 0;
                        row < rows;
                        row++
                ) {

                    String number =
                            row == 0
                                    ? String.valueOf(recordNumber)
                                    : "";


                    String stan =
                            row == 0
                                    ? safe(data.stan())
                                    : "";


                    String cid =
                            row == 0
                                    ? safe(data.correlationId())
                                    : "";


                    String hpdh =
                            row == 0
                                    ? safe(data.hpdhP37())
                                    : "";


                    String visa =
                            row == 0
                                    ? safe(data.issuerDe37())
                                    : "";


                    String caseName =
                            row < names.size()
                                    ? names.get(row)
                                    : "";


                    tableLine(
                            pad(
                                    number,
                                    numberWidth
                            )
                                    + " | "
                                    + pad(
                                    stan,
                                    stanWidth
                            )
                                    + " | "
                                    + pad(
                                    caseName,
                                    nameWidth
                            )
                                    + " | "
                                    + pad(
                                    cid,
                                    correlationWidth
                            )
                                    + " | "
                                    + pad(
                                    hpdh,
                                    hpdhWidth
                            )
                                    + " | "
                                    + pad(
                                    visa,
                                    visaWidth
                            ),
                            false
                    );
                }


                recordNumber++;
            }


            space();
        }


        private void tableLine(
                String value,
                boolean header
        ) {

            ensure(
                    1
            );


            current.add(
                    new PrintLine(
                            value,
                            header
                                    ? FontType.BOLD_MONO
                                    : FontType.MONO,
                            6
                    )
            );
        }


        private void addWrapped(
                String value,
                FontType type,
                int size,
                int width
        ) {

            if (value == null) {

                value =
                        "";
            }


            List<String> lines =
                    wrapFixed(
                            value,
                            width
                    );


            if (lines.isEmpty()) {

                lines =
                        List.of(
                                ""
                        );
            }


            for (String line : lines) {
                ensure(
                        1
                );

                current.add(
                        new PrintLine(
                                line,
                                type,
                                size
                        )
                );
            }
        }


        private void ensure(
                int required
        ) {

            if (
                    current.size()
                            + required
                            <= MAX_LINES
            ) {
                return;
            }

            pageBreak();
        }


        private static String pad(
                String value,
                int width
        ) {

            String v =
                    safe(value);


            if (v.length() > width) {

                return v.substring(
                        0,
                        width
                );
            }


            return v
                    + " ".repeat(
                    width
                            - v.length()
            );
        }


        private static String repeat(
                String value,
                int count
        ) {

            return value.repeat(
                    Math.max(
                            0,
                            count
                    )
            );
        }


        private static List<String> wrapFixed(
                String value,
                int width
        ) {

            List<String> result =
                    new ArrayList<>();


            if (value == null) {

                result.add(
                        ""
                );

                return result;
            }


            String normalized =
                    value.replace(
                            "\t",
                            "    "
                    );


            if (normalized.isEmpty()) {

                result.add(
                        ""
                );

                return result;
            }


            int position =
                    0;


            while (
                    position
                            < normalized.length()
            ) {

                int end =
                        Math.min(
                                normalized.length(),
                                position + width
                        );


                result.add(
                        normalized.substring(
                                position,
                                end
                        )
                );


                position =
                        end;
            }


            return result;
        }
    }


    /*
     * =========================================================
     * LÍNEA IMPRESA
     * =========================================================
     */

    private enum FontType {

        NORMAL,

        BOLD,

        MONO,

        BOLD_MONO
    }


    private record PrintLine(
            String text,
            FontType font,
            int size
    ) {
    }


    /*
     * =========================================================
     * PDF MÍNIMO SIN DEPENDENCIAS EXTERNAS
     * =========================================================
     *
     * Crea un PDF 1.4 utilizando solamente:
     *
     * - Helvetica
     * - Helvetica-Bold
     * - Courier
     * - Courier-Bold
     *
     * Todas son fuentes estándar PDF.
     */

    private static final class SimplePdfWriter {

        private static final int PAGE_WIDTH =
                842;

        private static final int PAGE_HEIGHT =
                595;

        private static final int LEFT =
                28;

        private static final int TOP =
                565;


        private SimplePdfWriter() {
        }


        static void write(
                Path output,
                List<List<PrintLine>> pages
        ) throws IOException {

            List<byte[]> objects =
                    new ArrayList<>();


            /*
             * Objetos:
             *
             * 1 = Catalog
             * 2 = Pages
             * 3 = Helvetica
             * 4 = Helvetica Bold
             * 5 = Courier
             * 6 = Courier Bold
             *
             * Después se crean:
             *
             * Page + Contents
             * para cada página.
             */

            objects.add(
                    bytes(
                            "<< /Type /Catalog /Pages 2 0 R >>"
                    )
            );


            /*
             * Placeholder de Pages.
             */
            objects.add(
                    new byte[0]
            );


            objects.add(
                    bytes(
                            "<< /Type /Font /Subtype /Type1 "
                                    + "/BaseFont /Helvetica "
                                    + "/Encoding /WinAnsiEncoding >>"
                    )
            );


            objects.add(
                    bytes(
                            "<< /Type /Font /Subtype /Type1 "
                                    + "/BaseFont /Helvetica-Bold "
                                    + "/Encoding /WinAnsiEncoding >>"
                    )
            );


            objects.add(
                    bytes(
                            "<< /Type /Font /Subtype /Type1 "
                                    + "/BaseFont /Courier "
                                    + "/Encoding /WinAnsiEncoding >>"
                    )
            );


            objects.add(
                    bytes(
                            "<< /Type /Font /Subtype /Type1 "
                                    + "/BaseFont /Courier-Bold "
                                    + "/Encoding /WinAnsiEncoding >>"
                    )
            );


            List<Integer> pageObjectNumbers =
                    new ArrayList<>();


            int pageNumber =
                    1;


            for (List<PrintLine> page : pages) {

                int pageObjectNumber =
                        objects.size() + 1;


                int contentObjectNumber =
                        pageObjectNumber + 1;


                pageObjectNumbers.add(
                        pageObjectNumber
                );


                String pageObject =
                        "<< /Type /Page "
                                + "/Parent 2 0 R "
                                + "/MediaBox [0 0 "
                                + PAGE_WIDTH
                                + " "
                                + PAGE_HEIGHT
                                + "] "
                                + "/Resources << "
                                + "/Font << "
                                + "/F1 3 0 R "
                                + "/F2 4 0 R "
                                + "/F3 5 0 R "
                                + "/F4 6 0 R "
                                + ">> "
                                + ">> "
                                + "/Contents "
                                + contentObjectNumber
                                + " 0 R "
                                + ">>";


                objects.add(
                        bytes(
                                pageObject
                        )
                );


                byte[] content =
                        pageContent(
                                page,
                                pageNumber,
                                pages.size()
                        );


                String streamHeader =
                        "<< /Length "
                                + content.length
                                + " >>\nstream\n";


                String streamFooter =
                        "\nendstream";


                ByteArrayOutputStream stream =
                        new ByteArrayOutputStream();


                stream.write(
                        bytes(
                                streamHeader
                        )
                );


                stream.write(
                        content
                );


                stream.write(
                        bytes(
                                streamFooter
                        )
                );


                objects.add(
                        stream.toByteArray()
                );


                pageNumber++;
            }


            StringBuilder kids =
                    new StringBuilder();


            for (Integer pageObject : pageObjectNumbers) {

                kids
                        .append(
                                pageObject
                        )
                        .append(
                                " 0 R "
                        );
            }


            objects.set(
                    1,
                    bytes(
                            "<< /Type /Pages /Kids ["
                                    + kids
                                    + "] /Count "
                                    + pageObjectNumbers.size()
                                    + " >>"
                    )
            );


            writePdf(
                    output,
                    objects
            );
        }


        /*
         * =====================================================
         * CONTENIDO DE PÁGINA
         * =====================================================
         */

        private static byte[] pageContent(
                List<PrintLine> lines,
                int pageNumber,
                int totalPages
        ) {

            StringBuilder content =
                    new StringBuilder();


            int y =
                    TOP;


            for (PrintLine line : lines) {

                String fontName =
                        switch (line.font()) {

                            case NORMAL ->
                                    "F1";

                            case BOLD ->
                                    "F2";

                            case MONO ->
                                    "F3";

                            case BOLD_MONO ->
                                    "F4";
                        };


                content.append(
                        "BT\n"
                );


                content.append(
                        "/"
                                + fontName
                                + " "
                                + line.size()
                                + " Tf\n"
                );


                content.append(
                        "1 0 0 1 "
                                + LEFT
                                + " "
                                + y
                                + " Tm\n"
                );


                content.append(
                        "("
                                + escapePdfText(
                                line.text()
                        )
                                + ") Tj\n"
                );


                content.append(
                        "ET\n"
                );


                y -=
                        Math.max(
                                10,
                                line.size() + 3
                        );
            }


            /*
             * Pie de página.
             */
            content.append(
                    "BT\n"
            );


            content.append(
                    "/F1 7 Tf\n"
            );


            content.append(
                    "1 0 0 1 700 18 Tm\n"
            );


            content.append(
                    "("
                            + "Pagina "
                            + pageNumber
                            + " de "
                            + totalPages
                            + ") Tj\n"
            );


            content.append(
                    "ET\n"
            );


            return bytes(
                    content.toString()
            );
        }


        /*
         * =====================================================
         * ESCRITURA PDF
         * =====================================================
         */

        private static void writePdf(
                Path output,
                List<byte[]> objects
        ) throws IOException {

            ByteArrayOutputStream pdf =
                    new ByteArrayOutputStream();


            pdf.write(
                    bytes(
                            "%PDF-1.4\n"
                    )
            );


            /*
             * Marca binaria recomendada.
             */
            pdf.write(
                    new byte[]{
                            '%',
                            (byte) 0xE2,
                            (byte) 0xE3,
                            (byte) 0xCF,
                            (byte) 0xD3,
                            '\n'
                    }
            );


            List<Integer> offsets =
                    new ArrayList<>();


            offsets.add(
                    0
            );


            for (
                    int i = 0;
                    i < objects.size();
                    i++
            ) {

                offsets.add(
                        pdf.size()
                );


                pdf.write(
                        bytes(
                                (i + 1)
                                        + " 0 obj\n"
                        )
                );


                pdf.write(
                        objects.get(i)
                );


                pdf.write(
                        bytes(
                                "\nendobj\n"
                        )
                );
            }


            int xrefOffset =
                    pdf.size();


            pdf.write(
                    bytes(
                            "xref\n"
                                    + "0 "
                                    + (objects.size() + 1)
                                    + "\n"
                    )
            );


            pdf.write(
                    bytes(
                            "0000000000 65535 f \n"
                    )
            );


            for (
                    int i = 1;
                    i <= objects.size();
                    i++
            ) {

                pdf.write(
                        bytes(
                                String.format(
                                        Locale.ROOT,
                                        "%010d 00000 n \n",
                                        offsets.get(i)
                                )
                        )
                );
            }


            pdf.write(
                    bytes(
                            "trailer\n"
                                    + "<< /Size "
                                    + (objects.size() + 1)
                                    + " /Root 1 0 R >>\n"
                                    + "startxref\n"
                                    + xrefOffset
                                    + "\n%%EOF"
                    )
            );


            Path parent =
                    output.toAbsolutePath()
                            .getParent();


            if (parent != null) {

                Files.createDirectories(
                        parent
                );
            }


            Files.write(
                    output,
                    pdf.toByteArray()
            );
        }


        /*
         * =====================================================
         * ESCAPAR TEXTO PDF
         * =====================================================
         */

        private static String escapePdfText(
                String value
        ) {

            if (value == null) {
                return "";
            }


            /*
             * Las fuentes estándar utilizadas trabajan con
             * WinAnsi. Mantenemos caracteres latinos comunes
             * y sustituimos caracteres problemáticos.
             */

            String normalized =
                    value
                            .replace(
                                    "└",
                                    "+"
                            )
                            .replace(
                                    "├",
                                    "+"
                            )
                            .replace(
                                    "│",
                                    "|"
                            )
                            .replace(
                                    "→",
                                    "->"
                            )
                            .replace(
                                    "←",
                                    "<-"
                            );


            return normalized
                    .replace(
                            "\\",
                            "\\\\"
                    )
                    .replace(
                            "(",
                            "\\("
                    )
                    .replace(
                            ")",
                            "\\)"
                    )
                    .replace(
                            "\r",
                            ""
                    )
                    .replace(
                            "\n",
                            " "
                    );
        }


        /*
         * =====================================================
         * BYTES WINDOWS-1252
         * =====================================================
         */

        private static byte[] bytes(
                String value
        ) {

            return value.getBytes(
                    StandardCharsets.ISO_8859_1
            );
        }
    }
}
