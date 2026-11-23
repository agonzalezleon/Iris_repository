package com.iris.decoder;

import com.iris.model.FieldNode;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class HpdhDecoder {

    private record S(String type, int length) {}

    private record ParseResult(FieldNode node, int next) {}

    private static final Map<Integer, S> FIXED = new HashMap<>();

    static {
        FIXED.put(3, new S("B", 3));
        FIXED.put(4, new S("B", 6));
        FIXED.put(7, new S("B", 5));
        FIXED.put(11, new S("B", 3));
        FIXED.put(12, new S("B", 3));
        FIXED.put(13, new S("B", 2));
        FIXED.put(14, new S("B", 2));
        FIXED.put(18, new S("B", 2));
        FIXED.put(22, new S("B", 2));
        FIXED.put(24, new S("B", 2));
        FIXED.put(25, new S("B", 1));

        FIXED.put(37, new S("A", 12));
        FIXED.put(38, new S("A", 6));
        FIXED.put(39, new S("A", 2));
        FIXED.put(41, new S("A", 8));
        FIXED.put(42, new S("A", 15));
        FIXED.put(43, new S("A", 40));

        FIXED.put(49, new S("B", 2));
        FIXED.put(52, new S("BIN", 8));
    }

    public List<FieldNode> decode(String raw) {

        List<FieldNode> out = new ArrayList<>();

        try {

            byte[] b = Hex.bytes(raw);

            if (b.length < 17) {
                return List.of(
                        FieldNode.leaf(
                                "RAW",
                                "Trama HPDH",
                                raw
                        )
                );
            }

            int p = 0;

            /*
             * LONGITUD
             */
            out.add(
                    FieldNode.leaf("LONGITUD", "", Hex.h(b, p, 2))
            );
            p += 2;

            /*
             * TPDU
             */
            out.add(
                    FieldNode.leaf("TPDU", "", Hex.h(b, p, 5))
            );
            p += 5;

            /*
             * MTI
             */
            out.add(
                    FieldNode.leaf("MTI", "", Hex.h(b, p, 2))
            );
            p += 2;

            /*
             * BITMAP
             */
            byte[] bitmap = Arrays.copyOfRange(b, p, p + 8);
            p += 8;

            out.add(
                    FieldNode.leaf("BITMAP", "", Hex.h(bitmap, 0, bitmap.length))
            );

            List<Integer> fields =
                    bits(bitmap);

            List<Integer> actualFields =
                    new ArrayList<>();

            for (int field : fields) {
                if (field != 1) {
                    actualFields.add(field);
                }
            }

            out.add(
                    FieldNode.leaf(
                            "CAMPOS PRESENTES",
                            "",
                            fieldList(actualFields)
                    )
            );
            /*
             * CAMPOS
             */
            for (int field : actualFields) {

                ParseResult result = parseField(
                        field,
                        b,
                        p
                );

                out.add(result.node());
                p = result.next();
            }

            /*
             * CONTROL FINAL
             */
            if (p != b.length) {

                out.add(
                        FieldNode.leaf(
                                "CONTROL.LONGITUD",
                                "Control de consumo",
                                "Bytes consumidos=" + p +
                                        " total=" + b.length
                        )
                );
            }

        } catch (Exception e) {

            out.add(
                    FieldNode.leaf(
                            "ERROR",
                            "Interpretación",
                            e.getMessage()
                    )
            );
        }

        return out;
    }

    private ParseResult parseField(
            int field,
            byte[] b,
            int p
    ) {

        S fixed = FIXED.get(field);

        if (fixed != null) {
            return fixed(
                    field,
                    b,
                    p,
                    fixed
            );
        }

        return switch (field) {

            case 2 ->
                    llvarBcd(
                            field,
                            b,
                            p
                    );

            case 35 ->
                    parseP35(
                            b,
                            p
                    );

            case 45 ->
                    llvarAscii(
                            field,
                            b,
                            p
                    );

            case 61 ->
                    parseP61(
                            b,
                            p
                    );

            case 48, 54, 55, 62, 63 ->
                    lllvar(
                            field,
                            b,
                            p
                    );

            default ->
                    new ParseResult(
                            FieldNode.leaf(
                                    "P" + field,
                                    "Campo presente",
                                    "Estructura no configurada; parsing detenido para evitar desalineación"
                            ),
                            b.length
                    );
        };
    }

    /*
     * =========================================================
     * CAMPOS FIJOS
     * =========================================================
     */

    private ParseResult fixed(
            int field,
            byte[] b,
            int p,
            S spec
    ) {

        require(
                b,
                p,
                spec.length()
        );

        String value;

        if (spec.type().equals("A")) {

            value = ascii(
                    b,
                    p,
                    spec.length()
            );

        } else {

            value = Hex.h(
                    b,
                    p,
                    spec.length()
            );
        }

        return new ParseResult(
                FieldNode.leaf(
                        "P" + field,
                        "",
                        value
                ),
                p + spec.length()
        );
    }

    /*
     * =========================================================
     * LLVAR BCD
     * =========================================================
     */

    private ParseResult llvarBcd(
            int field,
            byte[] b,
            int p
    ) {

        require(b, p, 1);

        int digits = bcdLength1(b[p]);

        p++;

        int bytes = (digits + 1) / 2;

        require(
                b,
                p,
                bytes
        );

        String value = Hex.h(
                b,
                p,
                bytes
        );

        List<FieldNode> children = new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.valueOf(digits)
                )
        );

        children.add(
                FieldNode.leaf(
                        "",
                        "Valor",
                        value
                )
        );

        return new ParseResult(
                FieldNode.node(
                        "P" + field,
                        "" + digits + " dígitos",
                        value,
                        children
                ),
                p + bytes
        );
    }

    private ParseResult parseP35(
            byte[] b,
            int p
    ) {

        /*
         * Posición 1-2 lógica del P35:
         * indicador de longitud.
         *
         * Físicamente viene compactado en BCD,
         * por eso ocupa 1 byte.
         */
        require(b, p, 1);

        int digits = bcdLength1(b[p]);

        p++;

        /*
         * El Track 2 viene compactado en BCD.
         * Dos dígitos por byte.
         */
        int valueBytes = (digits + 1) / 2;

        require(
                b,
                p,
                valueBytes
        );

        String track2Hex = Hex.h(
                b,
                p,
                valueBytes
        );

        /*
         * Convertimos la representación BCD
         * a la representación lógica del Track 2.
         *
         * El nibble D representa el separador "=".
         */
        String track2 =
                track2Hex.replace('D', '=');

        /*
         * Si la cantidad de dígitos es impar,
         * el último nibble puede corresponder
         * únicamente al relleno físico.
         */
        if (track2.length() > digits) {
            track2 = track2.substring(
                    0,
                    digits
            );
        }

        List<FieldNode> children =
                new ArrayList<>();

        /*
         * Longitud declarada de P35.
         */
        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.format(
                                "%02d",
                                digits
                        )
                )
        );

        // Estructura base del Track 2.
// PAN: posiciones 1-16
// Separador: posición 17
// Expiración: posiciones 18-21
// Service Code: posiciones 22-24
// Datos discrecionales: desde posición 25
// hasta la longitud declarada de P35.

        if (
                digits >= 24
                        &&
                        track2.length() >= 24
        ) {

            String pan =
                    track2.substring(
                            0,
                            16
                    );

            String separator =
                    track2.substring(
                            16,
                            17
                    );

            String expiration =
                    track2.substring(
                            17,
                            21
                    );

            String serviceCode =
                    track2.substring(
                            21,
                            24
                    );

            String discretionaryData =
                    track2.length() > 24
                            ? track2.substring(24)
                            : "";

            String maskedPan =
                    maskPan(
                            pan
                    );

            children.add(
                    FieldNode.leaf(
                            "",
                            "PAN",
                            maskedPan
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "Separador",
                            separator
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "Expiración (AAMM)",
                            expiration
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "Service Code",
                            serviceCode
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "Datos discrecionales",
                            discretionaryData
                    )
            );

        } else {

            children.add(
                    FieldNode.leaf(
                            "OBSERVACION",
                            "Track 2",
                            "Longitud insuficiente para desglosar PAN / Expiración / Service Code"
                    )
            );
        }

        /*
         * El valor principal de P35 se muestra
         * como Track 2 interpretado.
         *
         * Para evitar mostrar el PAN completo arriba,
         * también se enmascara el PAN en el valor total.
         */
        String displayTrack2 =
                maskTrack2(track2);

        return new ParseResult(
                FieldNode.node(
                        "P35",
                        "Track 2",
                        displayTrack2,
                        children
                ),
                p + valueBytes
        );
    }

    private static String maskPan(
            String pan
    ) {

        if (pan == null ||
                pan.length() < 10) {

            return "********";
        }

        int visibleStart = 6;
        int visibleEnd = 4;

        StringBuilder masked =
                new StringBuilder();

        masked.append(
                pan,
                0,
                visibleStart
        );

        int hidden =
                pan.length()
                        - visibleStart
                        - visibleEnd;

        masked.append(
                "*".repeat(
                        Math.max(
                                hidden,
                                0
                        )
                )
        );

        masked.append(
                pan.substring(
                        pan.length()
                                - visibleEnd
                )
        );

        return masked.toString();
    }


    private static String maskTrack2(
            String track2
    ) {

        if (track2 == null ||
                track2.length() < 16) {

            return track2;
        }

        String pan =
                track2.substring(
                        0,
                        16
                );

        return maskPan(pan)
                + track2.substring(16);
    }

    /*
     * =========================================================
     * LLVAR ASCII
     * =========================================================
     */

    private ParseResult llvarAscii(
            int field,
            byte[] b,
            int p
    ) {

        require(b, p, 1);

        int length = bcdLength1(b[p]);

        p++;

        require(
                b,
                p,
                length
        );

        String value = ascii(
                b,
                p,
                length
        );

        String raw = Hex.h(
                b,
                p,
                length
        );

        List<FieldNode> children = new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.valueOf(length)
                )
        );

        children.add(
                FieldNode.leaf(
                        "",
                        "Valor",
                        value
                )
        );

        return new ParseResult(
                FieldNode.node(
                        "P" + field,
                        "",
                        value,
                        children
                ),
                p + length
        );
    }

    private ParseResult parseP61(
            byte[] b,
            int p
    ) {

        /*
         * P61 - Partial Authorization
         *
         * Longitud física: 7 bytes
         *
         * Estructura:
         *
         * Bytes 1-2 : Total len
         *             N(4) compactado en BCD
         *
         * Bytes 3-4 : Data len
         *             N(4) compactado en BCD
         *
         * Bytes 5-7 : Data
         *             3 bytes ASCII
         *
         * Ejemplo:
         *
         * 00 05 00 03 30 31 31
         *
         * Interpretación:
         *
         * Total len = 0005
         * Data len  = 0003
         * Data      = 011
         *
         * IRIS interpreta la estructura recibida.
         * No valida el contenido.
         */

        require(
                b,
                p,
                7
        );

        /*
         * Total len
         * 2 bytes BCD = 4 posiciones numéricas
         */
        String totalLen =
                bcd(
                        b,
                        p,
                        2
                );

        p += 2;

        /*
         * Data len
         * 2 bytes BCD = 4 posiciones numéricas
         */
        String dataLen =
                bcd(
                        b,
                        p,
                        2
                );

        p += 2;

        /*
         * Data
         * 3 bytes ASCII
         */
        String data =
                ascii(
                        b,
                        p,
                        3
                );

        p += 3;

        List<FieldNode> children =
                new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Total len",
                        totalLen
                )
        );

        children.add(
                FieldNode.leaf(
                        "",
                        "Data len",
                        dataLen
                )
        );

        children.add(
                FieldNode.leaf(
                        "",
                        "Partial Authorization",
                        data
                )
        );

        return new ParseResult(
                FieldNode.node(
                        "P61",
                        "Partial Authorization",
                        totalLen + dataLen + data,
                        children
                ),
                p
        );
    }

    /*
     * =========================================================
     * LLLVAR
     * =========================================================
     */

    private ParseResult lllvar(
            int field,
            byte[] b,
            int p
    ) {

        require(
                b,
                p,
                2
        );

        int length = bcdLength2(
                b[p],
                b[p + 1]
        );

        p += 2;

        require(
                b,
                p,
                length
        );

        byte[] value = Arrays.copyOfRange(
                b,
                p,
                p + length
        );

        /*
         * P55 se mantiene como estructura binaria TLV.
         */
        if (field == 55) {

            List<FieldNode> children = new ArrayList<>();

            children.add(
                    FieldNode.leaf(
                            "",
                            "Longitud",
                            String.format("%04d", length)
                    )
            );

            children.addAll(
                    parseEmv(value)
            );

            return new ParseResult(
                    FieldNode.node(
                            "P55",
                            "EMV",
                            Hex.h(value, 0, value.length),
                            children
                    ),
                    p + length
            );
        }

        /*
         * P48: ASCII + desglose
         */
        if (field == 48) {

            return parseP48(
                    value,
                    length,
                    p
            );
        }

        /*
         * P63: mostrar valor completo limpio +
         * QC/QD debajo.
         */
        if (field == 63) {

            return parseP63Field(
                    value,
                    length,
                    p
            );
        }

        /*
         * P54, P62 y otros LLLVAR ASCII.
         */
        String cleanValue = ascii(
                value,
                0,
                value.length
        );

        String rawValue = Hex.h(
                value,
                0,
                value.length
        );

        List<FieldNode> children = new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.format("%04d", length)
                )
        );

        children.add(
                FieldNode.leaf(
                        "",
                        "Valor",
                        cleanValue
                )
        );

        return new ParseResult(
                FieldNode.node(
                        "P" + field,
                        "",
                        cleanValue,
                        children
                ),
                p + length
        );
    }

    /*
     * =========================================================
     * P48
     * =========================================================
     */

    private ParseResult parseP48(
            byte[] value,
            int length,
            int nextPosition
    ) {

        String cleanValue = ascii(
                value,
                0,
                value.length
        );

        String rawValue = Hex.h(
                value,
                0,
                value.length
        );

        List<FieldNode> children = new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.format("%04d", length)
                )
        );

        /*
         * Cada componente conocido ocupa 12 posiciones.
         *
         * Orden confirmado:
         *
         * 1. IVA
         * 2. Devolución IVA
         * 3. IAC
         */
        if (cleanValue.length() >= 36) {

            String iva =
                    cleanValue.substring(
                            0,
                            12
                    );

            String devolucionIva =
                    cleanValue.substring(
                            12,
                            24
                    );

            String iac =
                    cleanValue.substring(
                            24,
                            36
                    );

            children.add(
                    FieldNode.leaf(
                            "",
                            "IVA",
                            iva
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "Devolución IVA",
                            devolucionIva
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "IAC",
                            iac
                    )
            );

        } else {

            children.add(
                    FieldNode.leaf(
                            "OBSERVACION",
                            "P48",
                            "Longitud insuficiente para desglosar IVA / Devolución IVA / IAC"
                    )
            );
        }

        /*
         * IMPORTANTE:
         * arriba aparece el valor TOTAL limpio.
         */
        return new ParseResult(
                FieldNode.node(
                        "P48",
                        "",
                        cleanValue,
                        children
                ),
                nextPosition + length
        );
    }

    /*
     * =========================================================
     * P55 EMV
     * =========================================================
     */

    private List<FieldNode> parseEmv(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        while (p < value.length) {

            int start = p;

            String tag;

            int first =
                    value[p] & 0xFF;

            /*
             * Tags EMV de dos bytes que ya conocemos.
             */
            if (first == 0x9F ||
                    first == 0x5F) {

                require(
                        value,
                        p,
                        2
                );

                tag = Hex.h(
                        value,
                        p,
                        2
                );

                p += 2;

            } else {

                tag = Hex.h(
                        value,
                        p,
                        1
                );

                p++;
            }

            require(
                    value,
                    p,
                    1
            );

            int len =
                    value[p] & 0xFF;

            p++;

            require(
                    value,
                    p,
                    len
            );

            String tagValue =
                    Hex.h(
                            value,
                            p,
                            len
                    );

            p += len;

            List<FieldNode> children =
                    new ArrayList<>();

            children.add(
                    FieldNode.leaf(
                            "",
                            "Length",
                            String.format(
                                    "%02X",
                                    len
                            )
                    )
            );

            children.add(
                    FieldNode.leaf(
                            "",
                            "",
                            tagValue
                    )
            );

            out.add(
                    FieldNode.node(
                            tag,
                            emvName(tag),
                            tagValue,
                            children
                    )
            );

            if (p <= start) {
                break;
            }
        }

        return out;
    }

    /*
     * =========================================================
     * P63
     * =========================================================
     */

    private ParseResult parseP63Field(
            byte[] value,
            int length,
            int nextPosition
    ) {

        String cleanValue = ascii(
                value,
                0,
                value.length
        );

        String rawValue = Hex.h(
                value,
                0,
                value.length
        );

        List<FieldNode> children =
                new ArrayList<>();

        children.add(
                FieldNode.leaf(
                        "",
                        "Longitud",
                        String.format("%04d", length)
                )
        );

        children.addAll(
                parseP63(value)
        );

        return new ParseResult(
                FieldNode.node(
                        "P63",
                        "",
                        cleanValue,
                        children
                ),
                nextPosition + length
        );
    }

    private List<FieldNode> parseP63(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        // P63 de operación agregadora.
//
// Estructura física observada en canal:
// 8 posiciones = Terminal ID
// 9 posiciones = Comercio alterno
// 1 posición   = Flag agregador
// 2 posiciones = Filler
//
// Total = 20 bytes.
//
// Aquí solamente desglosamos el contenido recibido.
// QE y MERCH_ son construidos posteriormente por el adaptador.

        if (value.length == 20) {

            String terminalId =
                    ascii(
                            value,
                            0,
                            8
                    );

            String alternativeCommerce =
                    ascii(
                            value,
                            8,
                            9
                    );

            String aggregatorFlag =
                    ascii(
                            value,
                            17,
                            1
                    );

            String filler =
                    ascii(
                            value,
                            18,
                            2
                    );

            List<FieldNode> aggregator =
                    new ArrayList<>();

            aggregator.add(
                    FieldNode.leaf(
                            "",
                            "Terminal ID",
                            terminalId
                    )
            );

            aggregator.add(
                    FieldNode.leaf(
                            "",
                            "Comercio alterno",
                            alternativeCommerce
                    )
            );

            aggregator.add(
                    FieldNode.leaf(
                            "",
                            "Flag agregador",
                            aggregatorFlag
                    )
            );

            aggregator.add(
                    FieldNode.leaf(
                            "",
                            "Filler",
                            filler
                    )
            );

            out.add(
                    FieldNode.node(
                            "",
                            "Agregador",
                            "",
                            aggregator
                    )
            );

            return out;
        }

        /*
         * QC = 48 bytes
         */
        if (value.length >= 48) {

            byte[] qc =
                    Arrays.copyOfRange(
                            value,
                            0,
                            48
                    );

            out.add(
                    FieldNode.leaf(
                            "",
                            "Token QC",
                            ascii(
                                    qc,
                                    0,
                                    qc.length
                            )
                    )
            );
        }

        /*
         * QC + QD = 97 bytes
         */
        if (value.length >= 97) {

            byte[] qd =
                    Arrays.copyOfRange(
                            value,
                            48,
                            97
                    );

            List<FieldNode> nodes =
                    new ArrayList<>();

            int p = 0;

            nodes.add(
                    FieldNode.leaf(
                            "ID",
                            "Identificador",
                            ascii(qd, p, 2)
                    )
            );
            p += 2;

            nodes.add(
                    FieldNode.leaf(
                            "IND",
                            "Transaction Indicator",
                            ascii(qd, p, 2)
                    )
            );
            p += 2;

            nodes.add(
                    FieldNode.leaf(
                            "FOLIO",
                            "Folio",
                            ascii(qd, p, 10)
                    )
            );
            p += 10;

            nodes.add(
                    FieldNode.leaf(
                            "INSTALLMENTS",
                            "Installments",
                            ascii(qd, p, 2)
                    )
            );
            p += 2;

            nodes.add(
                    FieldNode.leaf(
                            "DAYS",
                            "Days lodging",
                            ascii(qd, p, 2)
                    )
            );
            p += 2;

            nodes.add(
                    FieldNode.leaf(
                            "UNUSED1",
                            "No usado",
                            ascii(qd, p, 2)
                    )
            );
            p += 2;

            nodes.add(
                    FieldNode.leaf(
                            "CURRENCY",
                            "Currency",
                            ascii(qd, p, 3)
                    )
            );
            p += 3;

            nodes.add(
                    FieldNode.leaf(
                            "DECIMALS",
                            "Number of decimals",
                            ascii(qd, p, 1)
                    )
            );
            p += 1;

            nodes.add(
                    FieldNode.leaf(
                            "AMOUNT_DCC",
                            "Transaction Amount DCC",
                            bcd(qd, p, 6)
                    )
            );
            p += 6;

            nodes.add(
                    FieldNode.leaf(
                            "RATE_DCC",
                            "Exchange Rate RAW",
                            bcd(qd, p, 6)
                    )
            );
            p += 6;

            nodes.add(
                    FieldNode.leaf(
                            "AMOUNT_USD",
                            "Transaction Amount USD",
                            bcd(qd, p, 6)
                    )
            );
            p += 6;

            nodes.add(
                    FieldNode.leaf(
                            "RATE_USD",
                            "Exchange Rate USD RAW",
                            bcd(qd, p, 5)
                    )
            );
            p += 5;

            nodes.add(
                    FieldNode.leaf(
                            "UNUSED2",
                            "No usado",
                            ascii(qd, p, 2)
                    )
            );

            out.add(
                    FieldNode.node(
                            "QD",
                            "Token QD · DCC",
                            "",
                            nodes
                    )
            );
        }

        return out;
    }

    /*
     * =========================================================
     * NOMBRES EMV
     * =========================================================
     */

    private static String emvName(
            String tag
    ) {

        return switch (tag) {

            case "82" ->
                    "Application Exchange Profile";

            case "9F36" ->
                    "Application Transaction Counter";

            case "9F26" ->
                    "Application Cryptogram";

            case "9F27" ->
                    "Crypt_infd";

            case "9F34" ->
                    "CVM_results";

            case "9F10" ->
                    "Issuer Application Data";

            case "9F33" ->
                    "Terminal Capability Profile";

            case "9F35" ->
                    "Term_type";

            case "95" ->
                    "Terminal Verification Results";

            case "9B" ->
                    "Trans_stat_inf";

            case "57" ->
                    "Track2 Data";

            case "9F21" ->
                    "Reserved";

            case "9F37" ->
                    "Unpredictable Number";

            case "9F02" ->
                    "Amount, Authorized";

            case "9F03" ->
                    "Amount, Other";

            case "5F25" ->
                    "Reservado";

            case "5F24" ->
                    "Application Expiration Date";

            case "5F34" ->
                    "Reservado";

            case "9F39" ->
                    "Reservado";

            case "9F1A" ->
                    "Terminal Country Code";

            case "5F2A" ->
                    "Transaction Currency Code";

            case "9A" ->
                    "Transaction Date";

            case "9C" ->
                    "Transaction Type";

            case "9F07" ->
                    "Reservado";

            case "9F1E" ->
                    "Ifd_sernum";

            case "5F28" ->
                    "Reservado";

            case "84" ->
                    "Dedicated File Name";

            case "9F08" ->
                    "Tag obligatorio HPDH";

            case "9F6E" ->
                    "Form factor";

            default ->
                    "EMV Tag";
        };
    }

    /*
     * =========================================================
     * UTILIDADES
     * =========================================================
     */

    private static String ascii(
            byte[] b,
            int p,
            int n
    ) {

        require(
                b,
                p,
                n
        );

        return new String(
                b,
                p,
                n,
                StandardCharsets.ISO_8859_1
        ).replace(' ', '·');
    }

    private static String bcd(
            byte[] b,
            int p,
            int n
    ) {

        require(
                b,
                p,
                n
        );

        return Hex.h(
                b,
                p,
                n
        );
    }

    private static int bcdLength1(
            byte x
    ) {

        int value =
                x & 0xFF;

        return ((value >> 4) & 0x0F) * 10
                + (value & 0x0F);
    }

    private static int bcdLength2(
            byte first,
            byte second
    ) {

        return bcdLength1(first) * 100
                + bcdLength1(second);
    }

    private static void require(
            byte[] b,
            int p,
            int n
    ) {

        if (p < 0 ||
                n < 0 ||
                p + n > b.length) {

            throw new IllegalArgumentException(
                    "Longitud declarada excede la trama en offset "
                            + p
            );
        }
    }

    private static List<Integer> bits(
            byte[] bitmap
    ) {

        List<Integer> result =
                new ArrayList<>();

        for (
                int i = 0;
                i < bitmap.length * 8;
                i++
        ) {

            if (
                    (
                            (bitmap[i / 8] & 0xFF)
                                    &
                                    (1 << (7 - i % 8))
                    ) != 0
            ) {

                result.add(
                        i + 1
                );
            }
        }

        return result;
    }
    private static String fieldList(
            List<Integer> fields
    ) {

        StringJoiner joiner =
                new StringJoiner(", ");

        for (int field : fields) {
            joiner.add(
                    String.valueOf(field)
            );
        }

        return joiner.toString();
    }
}