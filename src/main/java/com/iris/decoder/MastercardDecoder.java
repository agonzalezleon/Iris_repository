package com.iris.decoder;

import com.iris.model.FieldNode;

import java.nio.charset.Charset;
import java.util.*;

public final class MastercardDecoder {

    private static final Charset EBCDIC =
            Charset.forName("Cp037");

    private enum PhysicalType {
        FIXED_EBCDIC,
        FIXED_HEX,
        VARIABLE_EBCDIC_LL,
        VARIABLE_EBCDIC_LLL,
        VARIABLE_BINARY_LLL
    }

    private record FieldSpec(
            PhysicalType type,
            int size
    ) {}

    private record ParseResult(
            FieldNode node,
            int next
    ) {}

    private static final Map<Integer, FieldSpec> STRUCTURE =
            new HashMap<>();

    static {

        fixedEbcdic(3, 6);
        fixedEbcdic(4, 12);
        fixedEbcdic(5, 12);
        fixedEbcdic(6, 12);
        fixedEbcdic(7, 10);
        fixedEbcdic(9, 8);
        fixedEbcdic(10, 8);
        fixedEbcdic(11, 6);
        fixedEbcdic(12, 6);
        fixedEbcdic(13, 4);
        fixedEbcdic(14, 4);
        fixedEbcdic(15, 4);
        fixedEbcdic(16, 4);
        fixedEbcdic(18, 4);
        fixedEbcdic(22, 3);
        fixedEbcdic(23, 3);

        variableEbcdicLl(2);
        variableEbcdicLl(32);
        variableEbcdicLl(33);
        variableEbcdicLl(35);

        fixedEbcdic(37, 12);
        fixedEbcdic(38, 6);
        fixedEbcdic(39, 2);
        fixedEbcdic(41, 8);
        fixedEbcdic(42, 15);
        fixedEbcdic(43, 40);

        variableEbcdicLl(44);

        variableEbcdicLll(48);

        fixedEbcdic(49, 3);
        fixedEbcdic(50, 3);
        fixedEbcdic(51, 3);

        fixedHex(52, 8);

        variableEbcdicLll(54);

        variableBinaryLll(55);

        variableEbcdicLll(56);
        variableEbcdicLll(61);
        variableEbcdicLll(63);
        variableEbcdicLll(105);
        variableEbcdicLll(112);
        variableEbcdicLll(122);
        variableEbcdicLll(124);
        variableEbcdicLll(127);

        fixedEbcdic(70, 3);
        fixedEbcdic(90, 42);
    }

    public List<FieldNode> decode(
            String raw
    ) {

        try {

            byte[] data =
                    Hex.bytes(raw);

            if (data.length == 0) {
                return List.of();
            }

            return decodeNormal(data);

        } catch (Exception e) {

            return List.of(
                    leaf(
                            "ERROR",
                            "Interpretación: "
                                    + e.getMessage()
                    )
            );
        }
    }

    private List<FieldNode> decodeNormal(
            byte[] data
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;
        int declaredLength = -1;

        if (data.length >= 6) {

            int possibleLength =
                    ((data[0] & 0xFF) << 8)
                            |
                            (data[1] & 0xFF);

            if (possibleLength == data.length - 2) {

                declaredLength = possibleLength;

                out.add(
                        node(
                                "LONGITUD",
                                String.valueOf(possibleLength),
                                List.of(
                                        leaf(
                                                "Hex",
                                                Hex.h(
                                                        data,
                                                        0,
                                                        2
                                                )
                                        ),
                                        leaf(
                                                "Bytes declarados",
                                                String.valueOf(
                                                        possibleLength
                                                )
                                        )
                                )
                        )
                );

                p = 2;
            }
        }

        require(
                data,
                p,
                4
        );

        byte[] mtiBytes =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + 4
                );

        String mti =
                ebcdic(mtiBytes);

        out.add(
                node(
                        "MTI",
                        mti,
                        List.of(
                                leaf(
                                        "Hex",
                                        Hex.h(
                                                mtiBytes,
                                                0,
                                                mtiBytes.length
                                        )
                                ),
                                leaf(
                                        "Valor",
                                        mti
                                )
                        )
                )
        );

        p += 4;

        require(
                data,
                p,
                8
        );

        byte[] primaryBitmap =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + 8
                );

        p += 8;

        out.add(
                leaf(
                        "BITMAP PRIMARIO",
                        Hex.h(
                                primaryBitmap,
                                0,
                                primaryBitmap.length
                        )
                )
        );

        List<FieldNode> result =
                decodeDataElements(
                        data,
                        p,
                        primaryBitmap,
                        out
                );

        if (declaredLength >= 0) {

            result.add(
                    leaf(
                            "CONTROL LONGITUD",
                            declaredLength
                                    == data.length - 2
                                    ? "OK"
                                    : "NO COINCIDE"
                    )
            );
        }

        return result;
    }

    private List<FieldNode> decodeDataElements(
            byte[] data,
            int p,
            byte[] primaryBitmap,
            List<FieldNode> out
    ) {

        List<Integer> fields =
                new ArrayList<>(
                        setBits(
                                primaryBitmap,
                                0
                        )
                );

        if (fields.contains(1)) {

            require(
                    data,
                    p,
                    8
            );

            byte[] secondaryBitmap =
                    Arrays.copyOfRange(
                            data,
                            p,
                            p + 8
                    );

            p += 8;

            out.add(
                    leaf(
                            "BITMAP SECUNDARIO",
                            Hex.h(
                                    secondaryBitmap,
                                    0,
                                    secondaryBitmap.length
                            )
                    )
            );

            fields.addAll(
                    setBits(
                            secondaryBitmap,
                            64
                    )
            );
        }

        List<Integer> actualFields =
                new ArrayList<>();

        for (int field : fields) {

            if (field != 1) {
                actualFields.add(field);
            }
        }

        Collections.sort(actualFields);

        out.add(
                leaf(
                        "CAMPOS PRESENTES",
                        deList(actualFields)
                )
        );

        for (int field : actualFields) {

            FieldSpec spec =
                    STRUCTURE.get(field);

            if (spec == null) {

                out.add(
                        node(
                                "DE" + field,
                                "PRESENTE",
                                List.of(
                                        leaf(
                                                "Estado",
                                                "Campo identificado por bitmap"
                                        ),
                                        leaf(
                                                "Estructura",
                                                "Frontera física no definida"
                                        )
                                )
                        )
                );

                out.add(
                        leaf(
                                "CONTROL",
                                "Parsing detenido en DE"
                                        + field
                                        + " para evitar desalineación"
                        )
                );

                return out;
            }

            ParseResult result =
                    parseStructuralField(
                            field,
                            spec,
                            data,
                            p
                    );

            out.add(
                    result.node()
            );

            p = result.next();

            if (p > data.length) {

                throw new IllegalArgumentException(
                        "DE"
                                + field
                                + " excede la trama"
                );
            }
        }

        if (p < data.length) {

            out.add(
                    leaf(
                            "Bytes no interpretados",
                            Hex.h(
                                    data,
                                    p,
                                    data.length - p
                            )
                    )
            );

        } else if (p == data.length) {

            out.add(
                    leaf(
                            "CONTROL",
                            "Trama consumida completamente"
                    )
            );
        }

        return out;
    }

    private ParseResult parseStructuralField(
            int field,
            FieldSpec spec,
            byte[] data,
            int p
    ) {

        return switch (spec.type()) {

            case FIXED_EBCDIC ->
                    parseFixedEbcdic(
                            field,
                            spec,
                            data,
                            p
                    );

            case FIXED_HEX ->
                    parseFixedHex(
                            field,
                            spec,
                            data,
                            p
                    );

            case VARIABLE_EBCDIC_LL ->
                    parseVariableEbcdic(
                            field,
                            data,
                            p,
                            2
                    );

            case VARIABLE_EBCDIC_LLL ->
                    parseVariableEbcdic(
                            field,
                            data,
                            p,
                            3
                    );

            case VARIABLE_BINARY_LLL ->
                    parseVariableBinary(
                            field,
                            data,
                            p,
                            3
                    );
        };
    }

    private ParseResult parseFixedEbcdic(
            int field,
            FieldSpec spec,
            byte[] data,
            int p
    ) {

        require(
                data,
                p,
                spec.size()
        );

        byte[] value =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + spec.size()
                );

        String cleanValue =
                ebcdic(value);

        return new ParseResult(
                interpretKnownField(
                        field,
                        cleanValue,
                        value
                ),
                p + spec.size()
        );
    }

    private ParseResult parseFixedHex(
            int field,
            FieldSpec spec,
            byte[] data,
            int p
    ) {

        require(
                data,
                p,
                spec.size()
        );

        byte[] value =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + spec.size()
                );

        String physicalValue =
                Hex.h(
                        value,
                        0,
                        value.length
                );

        return new ParseResult(
                node(
                        "DE" + field,
                        physicalValue,
                        List.of(
                                leaf(
                                        "Longitud",
                                        spec.size()
                                                + " bytes"
                                ),
                                leaf(
                                        "Valor",
                                        physicalValue
                                )
                        )
                ),
                p + spec.size()
        );
    }

    private ParseResult parseVariableEbcdic(
            int field,
            byte[] data,
            int p,
            int lengthDigits
    ) {

        require(
                data,
                p,
                lengthDigits
        );

        byte[] lengthBytes =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + lengthDigits
                );

        String lengthText =
                ebcdic(lengthBytes);

        if (!lengthText.matches("\\d+")) {

            throw new IllegalArgumentException(
                    "Longitud EBCDIC inválida en DE"
                            + field
                            + ": "
                            + Hex.h(
                            lengthBytes,
                            0,
                            lengthBytes.length
                    )
            );
        }

        int length =
                Integer.parseInt(
                        lengthText
                );

        p += lengthDigits;

        require(
                data,
                p,
                length
        );

        byte[] value =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + length
                );

        String cleanValue =
                ebcdic(value);

        FieldNode interpreted =
                interpretVariableField(
                        field,
                        value,
                        length,
                        cleanValue,
                        false
                );

        return new ParseResult(
                interpreted,
                p + length
        );
    }

    private ParseResult parseVariableBinary(
            int field,
            byte[] data,
            int p,
            int lengthDigits
    ) {

        require(
                data,
                p,
                lengthDigits
        );

        byte[] lengthBytes =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + lengthDigits
                );

        String lengthText =
                ebcdic(lengthBytes);

        if (!lengthText.matches("\\d+")) {

            throw new IllegalArgumentException(
                    "Longitud EBCDIC inválida en DE"
                            + field
            );
        }

        int length =
                Integer.parseInt(
                        lengthText
                );

        p += lengthDigits;

        require(
                data,
                p,
                length
        );

        byte[] value =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + length
                );

        String physicalValue =
                Hex.h(
                        value,
                        0,
                        value.length
                );

        FieldNode interpreted =
                interpretVariableField(
                        field,
                        value,
                        length,
                        physicalValue,
                        true
                );

        return new ParseResult(
                interpreted,
                p + length
        );
    }

    private FieldNode interpretKnownField(
            int field,
            String cleanValue,
            byte[] physicalValue
    ) {
        if (field == 43) {

            return node(
                    "DE43",
                    visible(cleanValue),
                    parseDE43(cleanValue)
            );
        }

        if (field == 90) {

            return node(
                    "DE90",
                    visible(cleanValue),
                    parseDE90(cleanValue)
            );
        }

        return leaf(
                "DE" + field,
                visible(cleanValue)
        );
    }

    private FieldNode interpretVariableField(
            int field,
            byte[] value,
            int length,
            String displayValue,
            boolean binary
    ) {

        String visibleValue =
                binary
                        ? displayValue
                        : visible(displayValue);

        return switch (field) {

            case 2 -> {

                String masked =
                        maskPan(displayValue);

                yield node(
                        "DE2",
                        visible(masked),
                        List.of(
                                leaf(
                                        "Longitud",
                                        String.valueOf(length)
                                ),
                                leaf(
                                        "Valor",
                                        masked
                                )
                        )
                );
            }

            case 35 -> {

                String clean =
                        displayValue.replace(
                                'D',
                                '='
                        );

                clean =
                        maskTrack2(clean);
                clean =
                        visible(clean);

                yield node(
                        "DE35",
                        clean,
                        List.of(
                                leaf(
                                        "Longitud",
                                        String.valueOf(length)
                                ),
                                leaf(
                                        "Valor",
                                        clean
                                )
                        )
                );
            }

            case 48 ->
                    node(
                            "DE48",
                            visibleValue,
                            withPositionLength(
                                    length,
                                    parseDE48(
                                            displayValue
                                    )
                            )
                    );

            case 55 ->
                    node(
                            "DE55",
                            displayValue,
                            withLength(
                                    length,
                                    parseEmv(value)
                            )
                    );

            case 61 ->
                    node(
                            "DE61",
                            visibleValue,
                            withLength(
                                    length,
                                    parseDE61(
                                            displayValue
                                    )
                            )
                    );

            case 112 ->
                    node(
                            "DE112",
                            visibleValue,
                            withLength(
                                    length,
                                    parseDE112(
                                            displayValue
                                    )
                            )
                    );

            case 124 ->
                    node(
                            "DE124",
                            visibleValue,
                            withLength(
                                    length,
                                    parseDE124(
                                            displayValue
                                    )
                            )
                    );

            case 127 ->
                    node(
                            "DE127",
                            visibleValue,
                            withLength(
                                    length,
                                    parseDE127(
                                            displayValue
                                    )
                            )
                    );

            default ->
                    node(
                            "DE" + field,
                            visibleValue,
                            List.of(
                                    leaf(
                                            "Longitud",
                                            length + " bytes"
                                    ),
                                    leaf(
                                            "Valor",
                                            visibleValue
                                    )
                            )
                    );
        };
    }

    private List<FieldNode> parseEmv(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        while (p < value.length) {

            int tagStart = p;

            require(
                    value,
                    p,
                    1
            );

            int first =
                    value[p] & 0xFF;

            p++;

            if ((first & 0x1F) == 0x1F) {

                boolean more;

                do {

                    require(
                            value,
                            p,
                            1
                    );

                    int next =
                            value[p] & 0xFF;

                    p++;

                    more =
                            (next & 0x80) != 0;

                } while (more);
            }

            String tag =
                    Hex.h(
                            value,
                            tagStart,
                            p - tagStart
                    );

            require(
                    value,
                    p,
                    1
            );

            int lengthByte =
                    value[p] & 0xFF;

            p++;

            int tagLength;

            if ((lengthByte & 0x80) == 0) {

                tagLength =
                        lengthByte;

            } else {

                int count =
                        lengthByte & 0x7F;

                if (
                        count == 0
                                ||
                                count > 4
                ) {

                    throw new IllegalArgumentException(
                            "Longitud TLV inválida en tag "
                                    + tag
                    );
                }

                require(
                        value,
                        p,
                        count
                );

                tagLength = 0;

                for (int i = 0; i < count; i++) {

                    tagLength =
                            (tagLength << 8)
                                    |
                                    (value[p + i] & 0xFF);
                }

                p += count;
            }

            require(
                    value,
                    p,
                    tagLength
            );

            String tagValue =
                    Hex.h(
                            value,
                            p,
                            tagLength
                    );

            p += tagLength;

            out.add(
                    node(
                            tag,
                            tagValue,
                            List.of(
                                    leaf(
                                            "Longitud",
                                            String.valueOf(
                                                    tagLength
                                            )
                                    ),
                                    leaf(
                                            "Valor",
                                            tagValue
                                    )
                            )
                    )
            );
        }

        return out;
    }


    private List<FieldNode> parseDE43(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        if (value.length() < 40) {

            out.add(
                    leaf(
                            "Valor",
                            visible(value)
                    )
            );

            out.add(
                    leaf(
                            "CONTROL",
                            "DE43 recibido con "
                                    + value.length()
                                    + " de 40 posiciones"
                    )
            );

            return out;
        }

        addPosition(
                out,
                "Nombre del Comercio",
                value,
                0,
                27
        );

        addPosition(
                out,
                "Dirección o región",
                value,
                27,
                37
        );

        addPosition(
                out,
                "País",
                value,
                37,
                40
        );

        if (value.length() > 40) {

            out.add(
                    leaf(
                            "Datos posteriores",
                            visible(
                                    value.substring(40)
                            )
                    )
            );
        }

        return out;
    }


        private List<FieldNode> parseDE48(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        if (!value.isEmpty()
                &&
                !Character.isDigit(value.charAt(0))) {

            String initialValue =
                    value.substring(
                            0,
                            1
                    );

            String initialName =
                    initialValue.equals("T")
                            ? "TCC · Transaction Category Code"
                            : "Dato inicial";

            out.add(
                    leaf(
                            initialName,
                            visible(initialValue)
                    )
            );

            p++;
        }

        while (p < value.length()) {

            int elementStart =
                    p;

            if (p + 4 > value.length()) {

                out.add(
                        leaf(
                                "Datos restantes",
                                visible(
                                        value.substring(p)
                                )
                        )
                );

                break;
            }

            String element =
                    value.substring(
                            p,
                            p + 2
                    );

            p += 2;

            String lengthText =
                    value.substring(
                            p,
                            p + 2
                    );

            p += 2;

            if (!element.matches("\\d{2}")
                    ||
                    !lengthText.matches("\\d{2}")) {

                out.add(
                        leaf(
                                "Datos restantes",
                                visible(
                                        value.substring(
                                                elementStart
                                        )
                                )
                        )
                );

                break;
            }

            int elementLength =
                    Integer.parseInt(
                            lengthText
                    );

            if (p + elementLength > value.length()) {

                out.add(
                        node(
                                de48ElementName(element),
                                visible(
                                        value.substring(p)
                                ),
                                List.of(
                                        leaf(
                                                "Longitud declarada",
                                                lengthText
                                        ),
                                        leaf(
                                                "Data recibida",
                                                visible(
                                                        value.substring(p)
                                                )
                                        ),
                                        leaf(
                                                "CONTROL",
                                                "Sub-Elemento incompleto"
                                        )
                                )
                        )
                );

                break;
            }

            String elementData =
                    value.substring(
                            p,
                            p + elementLength
                    );

            p += elementLength;

            List<FieldNode> children =
                    new ArrayList<>();

            children.add(
                    leaf(
                            "Longitud",
                            lengthText
                    )
            );

            if (hasDE48Subfields(element)) {

                children.addAll(
                        parseDE48Subfields(
                                elementData
                        )
                );

            } else {

                children.add(
                        leaf(
                                "Data",
                                visible(elementData)
                        )
                );
            }

            out.add(
                    node(
                            de48ElementName(element),
                            visible(elementData),
                            children
                    )
            );
        }

        return out;
    }

    private List<FieldNode> parseDE48Subfields(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        while (p < value.length()) {

            int subfieldStart =
                    p;

            if (p + 4 > value.length()) {

                return List.of(
                        leaf(
                                "Data",
                                visible(value)
                        )
                );
            }

            String subfield =
                    value.substring(
                            p,
                            p + 2
                    );

            p += 2;

            String lengthText =
                    value.substring(
                            p,
                            p + 2
                    );

            p += 2;

            if (!subfield.matches("\\d{2}")
                    ||
                    !lengthText.matches("\\d{2}")) {

                return List.of(
                        leaf(
                                "Data",
                                visible(value)
                        )
                );
            }

            int subfieldLength =
                    Integer.parseInt(
                            lengthText
                    );

            if (p + subfieldLength > value.length()) {

                return List.of(
                        leaf(
                                "Data",
                                visible(value)
                        )
                );
            }

            String subfieldData =
                    value.substring(
                            p,
                            p + subfieldLength
                    );

            p += subfieldLength;

            out.add(
                    node(
                            "SF" + subfield,
                            visible(subfieldData),
                            List.of(
                                    leaf(
                                            "Longitud",
                                            lengthText
                                    ),
                                    leaf(
                                            "Data",
                                            visible(subfieldData)
                                    )
                            )
                    )
            );

            if (p <= subfieldStart) {
                break;
            }
        }

        return out;
    }

    private static boolean hasDE48Subfields(
            String element
    ) {

        return element.equals("22")
                || element.equals("37")
                || element.equals("42");
    }

    private static String de48ElementName(
            String element
    ) {

        return switch (element) {

            case "20" ->
                    "SE20 · Cardholder Verification Method";

            case "22" ->
                    "SE22 · Multi-Purpose Merchant Indicator";

            case "37" ->
                    "SE37 · Additional Merchant Data";

            case "42" ->
                    "SE42 · Electronic Commerce Indicators";

            case "61" ->
                    "SE61 · POS Data Extended Condition Codes";

            case "63" ->
                    "SE63 · Trace ID";

            case "87" ->
                    "SE87 · Card Validation Code Result";

            case "92" ->
                    "SE92 · CVC 2";

            case "95" ->
                    "SE95 · Mastercard Promotion Code";

            default ->
                    "SE" + element;
        };
    }


    private List<FieldNode> parseDE61(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        if (value.length() != 22) {

            out.add(
                    leaf(
                            "Valor",
                            visible(value)
                    )
            );

            return out;
        }

        addPosition(
                out,
                "61.1 · POS Terminal Attendance",
                value,
                0,
                1
        );

        addPosition(
                out,
                "61.2 · Reservado",
                value,
                1,
                2
        );

        addPosition(
                out,
                "61.3 · POS Terminal Location",
                value,
                2,
                3
        );

        addPosition(
                out,
                "61.4 · POS Cardholder Presence",
                value,
                3,
                4
        );

        addPosition(
                out,
                "61.5 · POS Card Presence",
                value,
                4,
                5
        );

        addPosition(
                out,
                "61.6 · POS Card Capture Capabilities",
                value,
                5,
                6
        );

        addPosition(
                out,
                "61.7 · POS Transaction Status",
                value,
                6,
                7
        );

        addPosition(
                out,
                "61.8 · POS Transaction Security",
                value,
                7,
                8
        );

        addPosition(
                out,
                "61.9 · POS Transaction Status Extended",
                value,
                8,
                9
        );

        addPosition(
                out,
                "61.10 · Cardholder-Activated Terminal Level",
                value,
                9,
                10
        );

        addPosition(
                out,
                "61.11 · POS Card Data Terminal Input Capability",
                value,
                10,
                11
        );

        addPosition(
                out,
                "61.12 · POS Authorization Life Cycle",
                value,
                11,
                13
        );

        addPosition(
                out,
                "61.13 · POS Country Code",
                value,
                13,
                16
        );

        addPosition(
                out,
                "61.14 · Acceptor Postal Code",
                value,
                16,
                22
        );

        return out;
    }

    private List<FieldNode> parseDE112(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        while (p < value.length()) {

            if (p + 6 > value.length()) {

                out.add(
                        leaf(
                                "Datos restantes",
                                visible(
                                        value.substring(p)
                                )
                        )
                );

                break;
            }

            String element =
                    value.substring(
                            p,
                            p + 3
                    );

            p += 3;

            String lengthText =
                    value.substring(
                            p,
                            p + 3
                    );

            p += 3;

            if (!lengthText.matches("\\d{3}")) {

                out.add(
                        leaf(
                                "Datos restantes",
                                visible(
                                        value.substring(
                                                p - 6
                                        )
                                )
                        )
                );

                break;
            }

            int length =
                    Integer.parseInt(
                            lengthText
                    );

            if (p + length > value.length()) {

                out.add(
                        leaf(
                                "Datos restantes",
                                visible(
                                        value.substring(
                                                p - 6
                                        )
                                )
                        )
                );

                break;
            }

            String elementValue =
                    value.substring(
                            p,
                            p + length
                    );

            p += length;

            String name =
                    switch (element) {

                        case "010" ->
                                "SE 010 · Installment Payment Data";

                        case "011" ->
                                "SE 011 · Customer ID";

                        default ->
                                "SE " + element;
                    };

            out.add(
                    node(
                            name,
                            visible(elementValue),
                            List.of(
                                    leaf(
                                            "Longitud",
                                            lengthText
                                    ),
                                    leaf(
                                            "Data",
                                            visible(elementValue)
                                    )
                            )
                    )
            );
        }

        return out;
    }

    private List<FieldNode> parseDE124(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        if (value.length() < 185) {

            out.add(
                    leaf(
                            "Valor",
                            visible(value)
                    )
            );

            out.add(
                    leaf(
                            "CONTROL",
                            "DE124 recibido con "
                                    + value.length()
                                    + " posiciones; estructura completa BNET = 185"
                    )
            );

            return out;
        }

        List<FieldNode> subfield1 =
                new ArrayList<>();

        addPosition(
                subfield1,
                "FIID",
                value,
                0,
                4
        );

        addPosition(
                subfield1,
                "Logical Network ID",
                value,
                4,
                8
        );

        addPosition(
                subfield1,
                "Valor constante",
                value,
                8,
                19
        );

        out.add(
                node(
                        "Subfield 1 · Transaction Information",
                        visible(value.substring(0, 19)),
                        subfield1
                )
        );

        List<FieldNode> subfield2 =
                new ArrayList<>();

        addPosition(
                subfield2,
                "Tax IVA",
                value,
                19,
                31
        );

        out.add(
                node(
                        "Subfield 2 · Tax IVA",
                        visible(value.substring(19, 31)),
                        subfield2
                )
        );

        List<FieldNode> subfield3 =
                new ArrayList<>();

        addPosition(
                subfield3,
                "Tax Amount Base",
                value,
                31,
                43
        );

        out.add(
                node(
                        "Subfield 3 · Tax Amount Base",
                        visible(value.substring(31, 43)),
                        subfield3
                )
        );

        List<FieldNode> subfield4 =
                new ArrayList<>();

        addPosition(
                subfield4,
                "Unique Merchant ID",
                value,
                43,
                53
        );

        addPosition(
                subfield4,
                "Espacios",
                value,
                53,
                62
        );

        addPosition(
                subfield4,
                "Terminal Group",
                value,
                62,
                66
        );

        addPosition(
                subfield4,
                "Retailer Region",
                value,
                66,
                70
        );

        out.add(
                node(
                        "Subfield 4 · Merchant Data",
                        visible(value.substring(43, 70)),
                        subfield4
                )
        );

        List<FieldNode> subfield5 =
                new ArrayList<>();

        addPosition(
                subfield5,
                "FIID",
                value,
                70,
                74
        );

        addPosition(
                subfield5,
                "Logical Network",
                value,
                74,
                78
        );

        addPosition(
                subfield5,
                "Valor constante",
                value,
                78,
                86
        );

        out.add(
                node(
                        "Subfield 5 · Terminal Acquirer Data",
                        visible(value.substring(70, 86)),
                        subfield5
                )
        );

        List<FieldNode> subfield6 =
                new ArrayList<>();

        addPosition(
                subfield6,
                "Acquirer Original Processing Code",
                value,
                86,
                92
        );

        out.add(
                node(
                        "Subfield 6 · Acquirer Original Processing Code",
                        visible(value.substring(86, 92)),
                        subfield6
                )
        );

        List<FieldNode> subfield7 =
                new ArrayList<>();

        addPosition(
                subfield7,
                "Bill Payment / Top Up Data",
                value,
                92,
                128
        );

        out.add(
                node(
                        "Subfield 7 · Bill Payment / Top Up Data",
                        visible(value.substring(92, 128)),
                        subfield7
                )
        );

        List<FieldNode> subfield8 =
                new ArrayList<>();

        addPosition(
                subfield8,
                "Local POS Data",
                value,
                128,
                129
        );

        out.add(
                node(
                        "Subfield 8 · Local POS Data",
                        visible(value.substring(128, 129)),
                        subfield8
                )
        );

        List<FieldNode> subfield9 =
                new ArrayList<>();

        addPosition(
                subfield9,
                "Local Response Codes",
                value,
                129,
                131
        );

        out.add(
                node(
                        "Subfield 9 · Local Response Codes",
                        visible(value.substring(129, 131)),
                        subfield9
                )
        );

        List<FieldNode> subfield10 =
                new ArrayList<>();

        addPosition(
                subfield10,
                "Original Message Type",
                value,
                131,
                135
        );

        addPosition(
                subfield10,
                "Sequence Number",
                value,
                135,
                147
        );

        addPosition(
                subfield10,
                "Original Transaction Date",
                value,
                147,
                151
        );

        addPosition(
                subfield10,
                "Original Transaction Time",
                value,
                151,
                157
        );

        addPosition(
                subfield10,
                "Capture Date",
                value,
                157,
                161
        );

        addPosition(
                subfield10,
                "Filler",
                value,
                161,
                173
        );

        out.add(
                node(
                        "Subfield 10 · Original Transaction Data",
                        visible(value.substring(131, 173)),
                        subfield10
                )
        );

        List<FieldNode> subfield11 =
                new ArrayList<>();

        addPosition(
                subfield11,
                "IAC Tax Amount",
                value,
                173,
                185
        );

        out.add(
                node(
                        "Subfield 11 · IAC Tax Amount",
                        visible(value.substring(173, 185)),
                        subfield11
                )
        );

        if (value.length() > 185) {

            out.add(
                    leaf(
                            "Datos posteriores",
                            visible(
                                    value.substring(185)
                            )
                    )
            );
        }

        return out;
    }

    private List<FieldNode> parseDE127(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        if (value.length() < 26) {

            out.add(
                    leaf(
                            "Valor",
                            visible(value)
                    )
            );

            return out;
        }

        addPosition(
                out,
                "127.1 · Transaction Date",
                value,
                0,
                4
        );

        addPosition(
                out,
                "127.2 · Transaction Local Time",
                value,
                4,
                10
        );

        addPosition(
                out,
                "127.3 · Retrieval Reference Number",
                value,
                10,
                22
        );

        addPosition(
                out,
                "127.4 · Transaction Identifier",
                value,
                22,
                26
        );

        if (value.length() > 26) {

            out.add(
                    leaf(
                            "Datos posteriores",
                            visible(
                                    value.substring(26)
                            )
                    )
            );
        }

        return out;
    }

    private List<FieldNode> parseDE90(
            String value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        if (value.length() < 42) {

            out.add(
                    leaf(
                            "Valor",
                            value
                    )
            );

            return out;
        }

        addPosition(
                out,
                "90.1 · Original Message Type",
                value,
                0,
                4
        );

        addPosition(
                out,
                "90.2 · Original Trace Audit",
                value,
                4,
                10
        );

        addPosition(
                out,
                "90.3 · Original Transmission Date Time",
                value,
                10,
                20
        );

        addPosition(
                out,
                "90.4 · Original Acquirer ID",
                value,
                20,
                31
        );

        addPosition(
                out,
                "90.5 · Original Forwarding Institution ID",
                value,
                31,
                42
        );

        return out;
    }

    private static void addPosition(
            List<FieldNode> out,
            String name,
            String value,
            int from,
            int to
    ) {

        if (
                from < 0
                        ||
                        to > value.length()
                        ||
                        from >= to
        ) {
            return;
        }

        out.add(
                leaf(
                        name,
                        visible(
                                value.substring(
                                        from,
                                        to
                                )
                        )
                )
        );
    }

    private List<FieldNode> withPositionLength(
            int length,
            List<FieldNode> children
    ) {

        List<FieldNode> result =
                new ArrayList<>();

        result.add(
                leaf(
                        "Longitud",
                        length + " posiciones"
                )
        );

        result.addAll(children);

        return result;
    }

    private List<FieldNode> withLength(
            int length,
            List<FieldNode> children
    ) {

        List<FieldNode> result =
                new ArrayList<>();

        result.add(
                leaf(
                        "Longitud",
                        length + " bytes"
                )
        );

        result.addAll(children);

        return result;
    }

    private static void fixedEbcdic(
            int field,
            int bytes
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.FIXED_EBCDIC,
                        bytes
                )
        );
    }

    private static void fixedHex(
            int field,
            int bytes
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.FIXED_HEX,
                        bytes
                )
        );
    }

    private static void variableEbcdicLl(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_EBCDIC_LL,
                        -1
                )
        );
    }

    private static void variableEbcdicLll(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_EBCDIC_LLL,
                        -1
                )
        );
    }

    private static void variableBinaryLll(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_BINARY_LLL,
                        -1
                )
        );
    }

    private static FieldNode leaf(
            String id,
            String value
    ) {

        return FieldNode.leaf(
                id,
                "",
                value
        );
    }

    private static FieldNode node(
            String id,
            String value,
            List<FieldNode> children
    ) {

        return FieldNode.node(
                id,
                "",
                value,
                children
        );
    }

    private static void require(
            byte[] data,
            int p,
            int length
    ) {

        if (
                p < 0
                        ||
                        length < 0
                        ||
                        p + length > data.length
        ) {

            throw new IllegalArgumentException(
                    "Longitud excede la trama en offset "
                            + p
                            + "; requeridos="
                            + length
                            + ", disponibles="
                            + Math.max(
                            0,
                            data.length - p
                    )
            );
        }
    }

    private static String ebcdic(
            byte[] value
    ) {

        return new String(
                value,
                EBCDIC
        );
    }

    private static String visible(
            String value
    ) {

        return value.replace(
                ' ',
                '·'
        );
    }

    private static String maskPan(
            String pan
    ) {

        if (
                pan == null
                        ||
                        pan.length() <= 10
        ) {

            return pan;
        }

        int hidden =
                pan.length() - 10;

        return pan.substring(
                0,
                6
        )
                +
                "*".repeat(hidden)
                +
                pan.substring(
                        pan.length() - 4
                );
    }

    private static String maskTrack2(
            String track2
    ) {

        int separator =
                track2.indexOf('=');

        if (separator < 0) {

            separator =
                    track2.indexOf('D');
        }

        if (separator <= 0) {

            return track2;
        }

        String pan =
                track2.substring(
                        0,
                        separator
                );

        return maskPan(pan)
                +
                track2.substring(
                        separator
                );
    }

    private static List<Integer> setBits(
            byte[] bitmap,
            int offset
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
                        offset
                                + i
                                + 1
                );
            }
        }

        return result;
    }

    private static String deList(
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
