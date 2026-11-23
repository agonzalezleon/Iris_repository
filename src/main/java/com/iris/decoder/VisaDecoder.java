package com.iris.decoder;

import com.iris.model.FieldNode;

import java.nio.charset.Charset;
import java.util.*;

public final class VisaDecoder {

    private static final Charset EBCDIC =
            Charset.forName("Cp037");

    /*
     * =========================================================
     * MODELO ESTRUCTURAL
     * =========================================================
     *
     * La estructura física está separada de la interpretación.
     *
     * Un DE puede ser extraído aunque no conozcamos todavía
     * su significado funcional, siempre que conozcamos:
     *
     * - longitud fija;
     * - longitud variable;
     * - codificación;
     * - o una regla segura para calcular su frontera.
     */

    private enum PhysicalType {

        FIXED_BCD,

        FIXED_EBCDIC,

        FIXED_HEX,

        VARIABLE_BCD,

        VARIABLE_HEX,

        VARIABLE_HEX_2BYTE_LENGTH
    }


    private record FieldSpec(
            PhysicalType type,
            int size,
            int logicalDigits
    ) {}


    private record ParseResult(
            FieldNode node,
            int next
    ) {}


    /*
     * =========================================================
     * CATÁLOGO ESTRUCTURAL BASE I
     * =========================================================
     *
     * IMPORTANTE:
     *
     * Este catálogo NO pretende definir qué significa cada DE.
     *
     * Solo define cómo localizar físicamente sus bytes.
     *
     * Los DE especiales se interpretan posteriormente.
     */

    private static final Map<Integer, FieldSpec> STRUCTURE =
            new HashMap<>();


    static {

        /*
         * NUMÉRICOS BCD FIJOS
         */

        fixedBcd(3, 3, 6);

        fixedBcd(4, 6, 12);

        fixedBcd(7, 5, 10);

        fixedBcd(11, 3, 6);

        fixedBcd(12, 3, 6);

        fixedBcd(13, 2, 4);

        fixedBcd(14, 2, 4);

        fixedBcd(18, 2, 4);

        fixedBcd(19, 2, 4);

        fixedBcd(22, 2, 4);

        fixedBcd(23, 2, 3);

        fixedBcd(25, 1, 2);

        fixedEbcdic(39, 2);

        fixedBcd(49, 2, 4);


        /*
         * EBCDIC FIJOS
         */

        fixedEbcdic(37, 12);

        fixedEbcdic(38, 6);

        fixedEbcdic(41, 8);

        fixedEbcdic(42, 15);

        fixedEbcdic(43, 40);


        /*
         * BINARIO / HEX FIJO
         */

        fixedHex(52, 8);


        /*
         * DE90
         *
         * Original Data Elements:
         * 42 posiciones BCD = 21 bytes.
         */
        fixedBcd(90, 21, 42);


        /*
         * VARIABLES BCD
         *
         * Primer byte = cantidad lógica de dígitos.
         */

        variableBcd(2);

        variableBcd(32);

        variableBcd(33);

        variableBcd(35);


        /*
         * VARIABLES CON LONGITUD DE 1 BYTE HEX
         */

        variableHex(44);

        variableHex(55);

        variableHex(60);

        variableHex(61);

        variableHex(62);

        variableHex(63);

        variableHex(104);

        variableHex2ByteLength(111);

        variableHex(117);

        variableHex(126);
    }


    /*
     * =========================================================
     * ENTRADA PRINCIPAL
     * =========================================================
     */

    public List<FieldNode> decode(
            String raw
    ) {

        try {

            byte[] data =
                    Hex.bytes(raw);


            if (data.length == 0) {
                return List.of();
            }


            /*
             * REJECT VISA
             */
            if ((data[0] & 0xFF) == 0x1A) {

                return decodeReject(
                        data
                );
            }


            /*
             * BASE I NORMAL
             */
            return decodeNormal(
                    data
            );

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


    /*
     * =========================================================
     * BASE I NORMAL
     * =========================================================
     */

    private List<FieldNode> decodeNormal(
            byte[] data
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        int p = 0;


        /*
         * PREFIJO
         */
        if (
                data.length >= 2
                        &&
                        data[0] == 0
                        &&
                        data[1] == 0
        ) {

            out.add(
                    leaf(
                            "PREFIJO",
                            "0000"
                    )
            );


            p = 2;
        }


        /*
         * HEADER VISA
         */
        require(
                data,
                p,
                1
        );


        int headerLength =
                data[p] & 0xFF;


        require(
                data,
                p,
                headerLength
        );


        out.add(
                leaf(
                        "HEADER VISA",
                        Hex.h(
                                data,
                                p,
                                headerLength
                        )
                )
        );


        p += headerLength;


        /*
         * MTI
         */
        require(
                data,
                p,
                2
        );


        out.add(
                leaf(
                        "MTI",
                        Hex.h(
                                data,
                                p,
                                2
                        )
                )
        );


        p += 2;


        /*
         * BITMAP PRIMARIO
         */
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
                        "BITMAP",
                        Hex.h(
                                primaryBitmap,
                                0,
                                primaryBitmap.length
                        )
                )
        );


        return decodeDataElements(
                data,
                p,
                primaryBitmap,
                out
        );
    }


    /*
     * =========================================================
     * VISA REJECT
     * =========================================================
     *
     * Posiciones confirmadas desde el byte 1A:
     *
     * Byte 1       = 1A
     * Bytes 25-26  = Reject Reason Code
     * Bytes 49-50  = MTI rechazado
     * Bytes 51-58  = Bitmap primario
     * Byte 59...   = DE Base I
     */

    private List<FieldNode> decodeReject(
            byte[] data
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        out.add(
                leaf(
                        "Tipo de respuesta Visa",
                        "REJECT"
                )
        );


        out.add(
                leaf(
                        "Identificador Reject",
                        "1A"
                )
        );


        if (data.length < 58) {

            out.add(
                    leaf(
                            "ERROR",
                            "Reject incompleto: "
                                    + "se requieren al menos 58 bytes"
                    )
            );


            return out;
        }


        /*
         * BYTES 25-26
         */
        out.add(
                leaf(
                        "Reject Reason Code",
                        Hex.h(
                                data,
                                24,
                                2
                        )
                )
        );


        /*
         * BYTES 49-50
         */
        out.add(
                leaf(
                        "MTI",
                        Hex.h(
                                data,
                                48,
                                2
                        )
                )
        );


        /*
         * BYTES 51-58
         */
        byte[] bitmap =
                Arrays.copyOfRange(
                        data,
                        50,
                        58
                );


        out.add(
                leaf(
                        "BITMAP",
                        Hex.h(
                                bitmap,
                                0,
                                bitmap.length
                        )
                )
        );


        /*
         * BYTE 59...
         *
         * MISMO MOTOR BASE I.
         */
        return decodeDataElements(
                data,
                58,
                bitmap,
                out
        );
    }


    /*
     * =========================================================
     * MOTOR ESTRUCTURAL BASE I
     * =========================================================
     */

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


        /*
         * BITMAP SECUNDARIO
         */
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
                            "BITMAP 65-128",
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


        /*
         * Lista completa visible.
         *
         * Esto es independiente de si conocemos
         * o no el significado del DE.
         */
        List<Integer> actualFields =
                new ArrayList<>();


        for (int field : fields) {

            if (field != 1) {
                actualFields.add(field);
            }
        }


        out.add(
                leaf(
                        "Campos presentes",
                        deList(actualFields)
                )
        );


        /*
         * RECORRER EN ORDEN NUMÉRICO
         */
        for (int field : actualFields) {

            /*
             * El bitmap ya confirmó que existe.
             *
             * Ahora solo necesitamos conocer
             * cómo obtener su frontera física.
             */
            FieldSpec spec =
                    STRUCTURE.get(field);


            if (spec == null) {

                /*
                 * Sabemos que está presente,
                 * pero NO inventamos una longitud.
                 */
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


                /*
                 * No podemos seguir leyendo bytes
                 * con seguridad porque desconocemos
                 * dónde comienza el siguiente DE.
                 */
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


        /*
         * CONTROL FINAL
         */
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
        }


        return out;
    }


    /*
     * =========================================================
     * EXTRACCIÓN ESTRUCTURAL
     * =========================================================
     */

    private ParseResult parseStructuralField(
            int field,
            FieldSpec spec,
            byte[] data,
            int p
    ) {

        return switch (spec.type()) {

            case FIXED_BCD ->

                    parseFixedBcd(
                            field,
                            spec,
                            data,
                            p
                    );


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


            case VARIABLE_BCD ->

                    parseVariableBcd(
                            field,
                            data,
                            p
                    );


            case VARIABLE_HEX ->

                    parseVariableHex(
                            field,
                            data,
                            p
                    );

            case VARIABLE_HEX_2BYTE_LENGTH ->

                    parseVariableHex2ByteLength(
                            field,
                            data,
                            p
                    );
        };
    }

    /*
     * =========================================================
     * BCD FIJO
     * =========================================================
     */

    private ParseResult parseFixedBcd(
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
                bcd(
                        value,
                        spec.logicalDigits()
                );


        /*
         * Segunda capa:
         * interpretación funcional si existe.
         */
        FieldNode node =
                interpretKnownField(
                        field,
                        cleanValue,
                        value
                );


        return new ParseResult(
                node,
                p + spec.size()
        );
    }


    /*
     * =========================================================
     * EBCDIC FIJO
     * =========================================================
     */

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
                visible(
                        ebcdic(value)
                );


        return new ParseResult(
                interpretKnownField(
                        field,
                        cleanValue,
                        value
                ),
                p + spec.size()
        );
    }


    /*
     * =========================================================
     * HEX FIJO
     * =========================================================
     */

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


        String cleanValue =
                Hex.h(
                        value,
                        0,
                        value.length
                );


        return new ParseResult(
                interpretKnownField(
                        field,
                        cleanValue,
                        value
                ),
                p + spec.size()
        );
    }


    /*
     * =========================================================
     * BCD VARIABLE
     * =========================================================
     */

    private ParseResult parseVariableBcd(
            int field,
            byte[] data,
            int p
    ) {

        require(
                data,
                p,
                1
        );


        /*
         * Cantidad lógica de dígitos.
         */
        int digits =
                data[p] & 0xFF;


        p++;


        int bytes =
                (digits + 1) / 2;


        require(
                data,
                p,
                bytes
        );


        byte[] value =
                Arrays.copyOfRange(
                        data,
                        p,
                        p + bytes
                );


        String cleanValue =
                bcd(
                        value,
                        digits
                );


        /*
         * PAN
         */
        if (field == 2) {

            cleanValue =
                    maskPan(
                            cleanValue
                    );
        }


        /*
         * TRACK 2
         */
        if (field == 35) {

            cleanValue =
                    cleanValue.replace(
                            'D',
                            '='
                    );


            cleanValue =
                    maskTrack2(
                            cleanValue
                    );
        }


        List<FieldNode> children =
                new ArrayList<>();


        children.add(
                leaf(
                        "Longitud",
                        String.valueOf(digits)
                )
        );


        /*
         * El valor arriba ya es visible,
         * pero lo dejamos también como hijo
         * porque en variables ayuda a auditar
         * su contenido lógico.
         */
        children.add(
                leaf(
                        "Valor",
                        cleanValue
                )
        );


        return new ParseResult(
                node(
                        "DE" + field,
                        cleanValue,
                        children
                ),
                p + bytes
        );
    }


    /*
     * =========================================================
     * VARIABLE HEX
     * =========================================================
     */

    private ParseResult parseVariableHex(
            int field,
            byte[] data,
            int p
    ) {

        require(
                data,
                p,
                1
        );


        /*
         * 1 byte de longitud hexadecimal.
         */
        int length =
                data[p] & 0xFF;


        p++;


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


        /*
         * Interpretación funcional separada
         * de la extracción física.
         */
        FieldNode interpreted =
                interpretVariableField(
                        field,
                        value,
                        length,
                        physicalValue
                );


        return new ParseResult(
                interpreted,
                p + length
        );
    }

    private ParseResult parseVariableHex2ByteLength(
            int field,
            byte[] data,
            int p
    ) {

        require(
                data,
                p,
                2
        );

        int length =
                ((data[p] & 0xFF) << 8)
                        |
                        (data[p + 1] & 0xFF);

        p += 2;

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
                        physicalValue
                );

        return new ParseResult(
                interpreted,
                p + length
        );
    }
    /*
     * =========================================================
     * SEGUNDA CAPA:
     * INTERPRETACIÓN FUNCIONAL
     * =========================================================
     */

    private FieldNode interpretKnownField(
            int field,
            String cleanValue,
            byte[] physicalValue
    ) {

        /*
         * Aunque no tengamos interpretación particular,
         * el campo YA fue extraído correctamente.
         */
        return leaf(
                "DE" + field,
                cleanValue
        );
    }


    /*
     * =========================================================
     * INTERPRETACIÓN DE VARIABLES
     * =========================================================
     */

    private FieldNode interpretVariableField(
            int field,
            byte[] value,
            int length,
            String physicalValue
    ) {

        return switch (field) {

            /*
             * DE44
             *
             * Extraído estructuralmente.
             * Por ahora conservamos valor técnico.
             */
            case 44 ->

                    node(
                            "DE44",
                            physicalValue,
                            List.of(
                                    leaf(
                                            "Longitud",
                                            length + " bytes"
                                    ),

                                    leaf(
                                            "Valor",
                                            physicalValue
                                    )
                            )
                    );


            /*
             * DE55 - EMV
             */
            case 55 ->

                    node(
                            "DE55",
                            physicalValue,
                            withLength(
                                    length,
                                    parseEmv(value)
                            )
                    );


            /*
             * DE60
             */
            case 60 ->

                    node(
                            "DE60",
                            bcd(
                                    value,
                                    value.length * 2
                            ),
                            withLength(
                                    length,
                                    parseDE60(value)
                            )
                    );

            /*
             * DE61 / 62 / 63
             */
            case 61,
                 62,
                 63 ->

                    node(
                            "DE" + field,
                            physicalValue,
                            withLength(
                                    length,
                                    parseInternalBitmap(
                                            field,
                                            value
                                    )
                            )
                    );


            /*
             * DE104
             */
            case 104 ->

                    node(
                            "DE104",
                            physicalValue,
                            withLength(
                                    length,
                                    parseDE104(value)
                            )
                    );

            case 111 ->

                    node(
                            "DE111",
                            physicalValue,
                            withLength(
                                    length,
                                    parseDE111(value)
                            )
                    );


            /*
             * DE117
             */
            case 117 ->

                    parseDE117(
                            value,
                            length
                    );


            /*
             * DE126
             */
            case 126 ->

                    node(
                            "DE126",
                            physicalValue,
                            withLength(
                                    length,
                                    parseDE126(value)
                            )
                    );


            /*
             * VARIABLE CON ESTRUCTURA CONOCIDA
             * PERO SIN INTERPRETACIÓN FUNCIONAL.
             *
             * NO se detiene.
             */
            default ->

                    node(
                            "DE" + field,
                            physicalValue,
                            List.of(
                                    leaf(
                                            "Longitud",
                                            length + " bytes"
                                    ),

                                    leaf(
                                            "Valor",
                                            physicalValue
                                    )
                            )
                    );
        };
    }


    /*
     * =========================================================
     * DE55 - EMV TLV
     * =========================================================
     */

    private List<FieldNode> parseEmv(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        int p = 0;


        /*
         * Algunas estructuras Base I contienen
         * bytes previos al TLV EMV.
         *
         * Buscamos el inicio válido únicamente dentro
         * del DE55 ya aislado, no en toda la trama.
         */
        if (
                value.length >= 3
                        &&
                        (value[0] & 0xFF) == 0x01
        ) {

            /*
             * Conservamos esos bytes como estructura previa.
             */
            out.add(
                    leaf(
                            "Estructura previa",
                            Hex.h(
                                    value,
                                    0,
                                    Math.min(
                                            3,
                                            value.length
                                    )
                            )
                    )
            );


            p = Math.min(
                    3,
                    value.length
            );
        }


        while (p < value.length) {

            int first =
                    value[p] & 0xFF;


            String tag;


            /*
             * TAG BER-TLV
             */
            if ((first & 0x1F) == 0x1F) {

                require(
                        value,
                        p,
                        2
                );


                tag =
                        Hex.h(
                                value,
                                p,
                                2
                        );


                p += 2;

            } else {

                tag =
                        Hex.h(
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


            int tagLength =
                    value[p] & 0xFF;


            p++;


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


    /*
     * =========================================================
     * DE60
     * =========================================================
     */

    private List<FieldNode> parseDE60(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        // DE60 es NUM.
        // El contenido viene compactado en BCD.
        String clean =
                bcd(
                        value,
                        value.length * 2
                );


        out.add(
                leaf(
                        "Valor",
                        clean
                )
        );


        String[] names = {

                "Terminal Type",

                "Terminal Entry Capability",

                "Chip Condition Code",

                "Special Condition Indicator",

                "Merchant Group Indicator",

                "Chip Transaction Indicator",

                "Chip Card Authentication Reliability Indicator",

                "Mail/Phone/Electronic Commerce and Payment Indicator",

                "Cardholder ID Method Indicator",

                "Partial Authorization"
        };


        int[] widths = {

                1,

                1,

                1,

                1,

                2,

                1,

                1,

                2,

                1,

                1
        };


        int p = 0;


        for (
                int i = 0;
                i < widths.length
                        &&
                        p + widths[i] <= clean.length();
                i++
        ) {

            String subValue =
                    clean.substring(
                            p,
                            p + widths[i]
                    );


            out.add(
                    leaf(
                            "60."
                                    + (i + 1)
                                    + " · "
                                    + names[i],
                            subValue
                    )
            );


            p += widths[i];
        }


        return out;
    }


    /*
     * =========================================================
     * BITMAP INTERNO
     *
     * DE61 / DE62 / DE63
     * =========================================================
     */

    private List<FieldNode> parseInternalBitmap(
            int field,
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        /*
         * DE62 observado:
         * bitmap interno de 8 bytes.
         *
         * DE63 observado:
         * bitmap interno de 4 bytes.
         */
        int bitmapLength;


        if (field == 63) {

            bitmapLength = 4;

        } else {

            bitmapLength = 8;
        }


        if (value.length < bitmapLength) {

            out.add(
                    leaf(
                            "Valor",
                            Hex.h(
                                    value,
                                    0,
                                    value.length
                            )
                    )
            );


            return out;
        }


        byte[] bitmap =
                Arrays.copyOfRange(
                        value,
                        0,
                        bitmapLength
                );


        List<Integer> active =
                setBits(
                        bitmap,
                        0
                );


        out.add(
                leaf(
                        "Bitmap interno",
                        Hex.h(
                                bitmap,
                                0,
                                bitmap.length
                        )
                )
        );


        out.add(
                leaf(
                        "Subcampos presentes",
                        join(active)
                )
        );


        /*
         * No inventamos fronteras internas
         * todavía cuando no están documentadas.
         *
         * Pero DE completo ya fue aislado correctamente,
         * por lo que el parser sí puede continuar
         * al siguiente DE.
         */
        if (value.length > bitmapLength) {

            out.add(
                    leaf(
                            "Datos subcampos",
                            Hex.h(
                                    value,
                                    bitmapLength,
                                    value.length
                                            - bitmapLength
                            )
                    )
            );
        }


        return out;
    }


    /*
     * =========================================================
     * DE104
     * =========================================================
     */

    private List<FieldNode> parseDE104(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;


        while (p < value.length) {

            require(
                    value,
                    p,
                    3
            );


            // Tag = 1 byte.
            String tag =
                    Hex.h(
                            value,
                            p,
                            1
                    );

            p++;


            // Longitud del Tag = 2 bytes.
            int tagLength =
                    ((value[p] & 0xFF) << 8)
                            |
                            (value[p + 1] & 0xFF);

            p += 2;


            require(
                    value,
                    p,
                    tagLength
            );


            byte[] tagValue =
                    Arrays.copyOfRange(
                            value,
                            p,
                            p + tagLength
                    );

            p += tagLength;


            List<FieldNode> children =
                    new ArrayList<>();


            children.add(
                    leaf(
                            "Longitud",
                            String.valueOf(
                                    tagLength
                            )
                    )
            );


            // TAG 56
            // Comercio agregador.
            if (
                    tag.equals("56")
                            &&
                            tagValue.length >= 2
            ) {

                int q = 0;


                String subElement =
                        Hex.h(
                                tagValue,
                                q,
                                1
                        );

                q++;


                int subLength =
                        tagValue[q] & 0xFF;

                q++;


                require(
                        tagValue,
                        q,
                        subLength
                );


                byte[] subValue =
                        Arrays.copyOfRange(
                                tagValue,
                                q,
                                q + subLength
                        );


                String commerce =
                        visible(
                                ebcdic(
                                        subValue
                                )
                        );


                List<FieldNode> subChildren =
                        new ArrayList<>();


                subChildren.add(
                        leaf(
                                "Longitud",
                                String.valueOf(
                                        subLength
                                )
                        )
                );


                subChildren.add(
                        leaf(
                                "Valor",
                                commerce
                        )
                );


                children.add(
                        node(
                                subElement
                                        + " · Comercio alterno",
                                commerce,
                                subChildren
                        )
                );


                out.add(
                        node(
                                "56 · Comercio agregador",
                                Hex.h(
                                        tagValue,
                                        0,
                                        tagValue.length
                                ),
                                children
                        )
                );


                continue;
            }


            // TAG 57
            // Compensación.
            if (
                    tag.equals("57")
                            &&
                            tagValue.length >= 2
            ) {

                int q = 0;


                String subField =
                        Hex.h(
                                tagValue,
                                q,
                                1
                        );

                q++;


                int subLength =
                        tagValue[q] & 0xFF;

                q++;


                require(
                        tagValue,
                        q,
                        subLength
                );


                String subValue =
                        Hex.h(
                                tagValue,
                                q,
                                subLength
                        );


                List<FieldNode> subChildren =
                        new ArrayList<>();


                subChildren.add(
                        leaf(
                                "Longitud",
                                String.valueOf(
                                        subLength
                                )
                        )
                );


                subChildren.add(
                        leaf(
                                "Valor",
                                subValue
                        )
                );


                String subName =
                        subField.equals("83")
                                ? "83 · Fecha máxima"
                                : subField;


                children.add(
                        node(
                                subName,
                                subValue,
                                subChildren
                        )
                );


                out.add(
                        node(
                                "57 · Compensación",
                                Hex.h(
                                        tagValue,
                                        0,
                                        tagValue.length
                                ),
                                children
                        )
                );


                continue;
            }


            // TAG 5D
            // Cuotas.
            if (
                    tag.equals("5D")
                            &&
                            tagValue.length >= 2
            ) {

                int q = 0;


                String subField =
                        Hex.h(
                                tagValue,
                                q,
                                1
                        );

                q++;


                int subLength =
                        tagValue[q] & 0xFF;

                q++;


                require(
                        tagValue,
                        q,
                        subLength
                );


                String subValue =
                        Hex.h(
                                tagValue,
                                q,
                                subLength
                        );


                List<FieldNode> subChildren =
                        new ArrayList<>();


                subChildren.add(
                        leaf(
                                "Longitud",
                                String.valueOf(
                                        subLength
                                )
                        )
                );


                subChildren.add(
                        leaf(
                                "Valor",
                                subValue
                        )
                );


                String subName =
                        subField.equals("03")
                                ? "03 · Número de cuotas"
                                : subField;


                children.add(
                        node(
                                subName,
                                subValue,
                                subChildren
                        )
                );


                out.add(
                        node(
                                "5D · Cuotas",
                                Hex.h(
                                        tagValue,
                                        0,
                                        tagValue.length
                                ),
                                children
                        )
                );


                continue;
            }


            // Cualquier otro Tag permanece visible
            // aunque todavía no tenga interpretación funcional.
            children.add(
                    leaf(
                            "Valor",
                            Hex.h(
                                    tagValue,
                                    0,
                                    tagValue.length
                            )
                    )
            );


            out.add(
                    node(
                            tag,
                            Hex.h(
                                    tagValue,
                                    0,
                                    tagValue.length
                            ),
                            children
                    )
            );
        }


        return out;
    }

    /*
     * =========================================================
     * DE111 - ADDITIONAL TRANSACTION SPECIFIC DATA
     * =========================================================
     */

    private List<FieldNode> parseDE111(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();

        int p = 0;

        while (p < value.length) {

            /*
             * Dataset:
             *
             * 1 byte  = Dataset ID
             * 2 bytes = Dataset Length
             * N bytes = TLV Data
             */

            require(
                    value,
                    p,
                    3
            );

            String datasetId =
                    Hex.h(
                            value,
                            p,
                            1
                    );

            p++;

            int datasetLength =
                    ((value[p] & 0xFF) << 8)
                            |
                            (value[p + 1] & 0xFF);

            p += 2;

            require(
                    value,
                    p,
                    datasetLength
            );

            int datasetEnd =
                    p + datasetLength;

            List<FieldNode> datasetChildren =
                    new ArrayList<>();

            datasetChildren.add(
                    leaf(
                            "Dataset Length",
                            datasetLength + " bytes"
                    )
            );

            /*
             * TLV:
             *
             * 1 byte  = Tag
             * 1 byte  = Length
             * N bytes = Value
             */

            while (p < datasetEnd) {

                require(
                        value,
                        p,
                        2
                );

                String tag =
                        Hex.h(
                                value,
                                p,
                                1
                        );

                p++;

                int tagLength =
                        value[p] & 0xFF;

                p++;

                require(
                        value,
                        p,
                        tagLength
                );

                byte[] tagValue =
                        Arrays.copyOfRange(
                                value,
                                p,
                                p + tagLength
                        );

                p += tagLength;

                String displayValue;

                /*
                 * Campos AN / ANS:
                 *
                 * 80 = Exchange Rate Provider
                 * 81 = Rate Table ID
                 * C0 = Agreement ID
                 *
                 * Se muestran interpretados como EBCDIC.
                 */
                if (
                        "80".equals(tag)
                                ||
                                "81".equals(tag)
                                ||
                                "C0".equals(tag)
                ) {

                    displayValue =
                            visible(
                                    ebcdic(
                                            tagValue
                                    )
                            );

                } else {

                    /*
                     * Campos numéricos/binarios:
                     *
                     * 82
                     * 8E
                     * 8F
                     *
                     * Se muestra el contenido recibido
                     * sin evaluar su valor.
                     */
                    displayValue =
                            Hex.h(
                                    tagValue,
                                    0,
                                    tagValue.length
                            );
                }

                List<FieldNode> tagChildren =
                        new ArrayList<>();

                tagChildren.add(
                        leaf(
                                "Longitud",
                                tagLength + " bytes"
                        )
                );

                tagChildren.add(
                        leaf(
                                "Valor",
                                displayValue
                        )
                );

                String tagName;

                if ("01".equals(datasetId)) {

                    tagName =
                            switch (tag) {

                                case "80" ->
                                        "80 · Exchange Rate Provider";

                                case "81" ->
                                        "81 · Rate Table ID";

                                case "82" ->
                                        "82 · Exchange Rate";

                                case "8E" ->
                                        "8E · Persistent FX Eligible Indicator";

                                case "8F" ->
                                        "8F · Persistent FX Applied Indicator";

                                default ->
                                        tag;
                            };

                } else if ("02".equals(datasetId)) {

                    tagName =
                            switch (tag) {

                                case "C0" ->
                                        "C0 · Agreement ID";

                                default ->
                                        tag;
                            };

                } else {

                    tagName = tag;
                }

                datasetChildren.add(
                        node(
                                tagName,
                                displayValue,
                                tagChildren
                        )
                );
            }

            String datasetName;

            if ("01".equals(datasetId)) {

                datasetName =
                        "Dataset 01 · Rate Information";

            } else if ("02".equals(datasetId)) {

                datasetName =
                        "Dataset 02 · Jurisdiction and Settlement Data";

            } else {

                datasetName =
                        "Dataset " + datasetId;
            }

            out.add(
                    node(
                            datasetName,
                            datasetId,
                            datasetChildren
                    )
            );
        }

        return out;
    }


    /*
     * =========================================================
     * DE117
     *
     * NATIONAL USE COLOMBIA
     * =========================================================
     *
     * La longitud ya fue consumida por
     * parseVariableHex().
     *
     * VALUE:
     *
     * bytes 1-3 = código país origen EBCDIC
     * resto     = Uso Local Colombia EBCDIC
     */

    private FieldNode parseDE117(
            byte[] value,
            int length
    ) {

        List<FieldNode> children =
                new ArrayList<>();


        children.add(
                leaf(
                        "Longitud",
                        length + " bytes"
                )
        );


        if (value.length < 3) {

            return node(
                    "DE117",
                    visible(
                            ebcdic(value)
                    ),
                    children
            );
        }


        /*
         * COUNTRY CODE
         */
        String country =
                visible(
                        ebcdic(
                                Arrays.copyOfRange(
                                        value,
                                        0,
                                        3
                                )
                        )
                );


        /*
         * USO LOCAL
         */
        String localUse =
                visible(
                        ebcdic(
                                Arrays.copyOfRange(
                                        value,
                                        3,
                                        value.length
                                )
                        )
                );


        children.add(
                leaf(
                        "Código país origen",
                        country
                )
        );


        children.add(
                leaf(
                        "Uso Local Colombia",
                        localUse
                )
        );


        /*
         * El valor principal queda interpretado.
         *
         * Ejemplo:
         *
         * 170·096&b0000200096!bC800074...
         */
        String display =
                country
                        + "·"
                        + localUse;


        return node(
                "DE117",
                display,
                children
        );
    }


    /*
     * =========================================================
     * DE126
     * =========================================================
     */

    private List<FieldNode> parseDE126(
            byte[] value
    ) {

        List<FieldNode> out =
                new ArrayList<>();


        if (value.length < 8) {

            out.add(
                    leaf(
                            "Valor",
                            Hex.h(
                                    value,
                                    0,
                                    value.length
                            )
                    )
            );


            return out;
        }


        byte[] bitmap =
                Arrays.copyOfRange(
                        value,
                        0,
                        8
                );


        List<Integer> active =
                setBits(
                        bitmap,
                        0
                );


        out.add(
                leaf(
                        "Bitmap interno",
                        Hex.h(
                                bitmap,
                                0,
                                bitmap.length
                        )
                )
        );


        out.add(
                leaf(
                        "Subcampos presentes",
                        join(active)
                )
        );


        if (value.length > 8) {

            out.add(
                    leaf(
                            "Datos subcampos",
                            Hex.h(
                                    value,
                                    8,
                                    value.length - 8
                            )
                    )
            );
        }


        /*
         * DCC
         */
        if (active.contains(19)) {

            out.add(
                    leaf(
                            "126.19 · DCC",
                            "Presente"
                    )
            );
        }


        return out;
    }


    /*
     * =========================================================
     * LONGITUD COMO HIJO
     * =========================================================
     */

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


        result.addAll(
                children
        );


        return result;
    }


    /*
     * =========================================================
     * REGISTRO DE ESTRUCTURAS
     * =========================================================
     */

    private static void fixedBcd(
            int field,
            int bytes,
            int digits
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.FIXED_BCD,
                        bytes,
                        digits
                )
        );
    }


    private static void fixedEbcdic(
            int field,
            int bytes
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.FIXED_EBCDIC,
                        bytes,
                        -1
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
                        bytes,
                        -1
                )
        );
    }


    private static void variableBcd(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_BCD,
                        -1,
                        -1
                )
        );
    }


    private static void variableHex(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_HEX,
                        -1,
                        -1
                )
        );
    }

    private static void variableHex2ByteLength(
            int field
    ) {

        STRUCTURE.put(
                field,
                new FieldSpec(
                        PhysicalType.VARIABLE_HEX_2BYTE_LENGTH,
                        -1,
                        -1
                )
        );
    }

    /*
     * =========================================================
     * FIELD NODE
     * =========================================================
     */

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


    /*
     * =========================================================
     * CONTROL ESTRUCTURAL
     * =========================================================
     */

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
                        p + length
                                > data.length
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


    /*
     * =========================================================
     * BCD
     * =========================================================
     */

    private static String bcd(
            byte[] value,
            int digits
    ) {

        String raw =
                Hex.h(
                        value,
                        0,
                        value.length
                );


        if (digits < 0) {
            return raw;
        }


        return raw.substring(
                0,
                Math.min(
                        digits,
                        raw.length()
                )
        );
    }


    /*
     * =========================================================
     * EBCDIC
     * =========================================================
     */

    private static String ebcdic(
            byte[] value
    ) {

        return new String(
                value,
                EBCDIC
        );
    }


    /*
     * Espacios visibles.
     */
    private static String visible(
            String value
    ) {

        return value.replace(
                ' ',
                '·'
        );
    }


    /*
     * =========================================================
     * PAN
     * =========================================================
     */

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


        return pan.substring(
                0,
                6
        )
                +
                "*".repeat(
                        pan.length() - 10
                )
                +
                pan.substring(
                        pan.length() - 4
                );
    }


    /*
     * =========================================================
     * TRACK 2
     * =========================================================
     */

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


    /*
     * =========================================================
     * BITMAP
     * =========================================================
     */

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


    /*
     * =========================================================
     * CAMPOS PRESENTES
     * =========================================================
     */

    private static String deList(
            List<Integer> fields
    ) {

        StringJoiner joiner =
                new StringJoiner(", ");


        for (int field : fields) {

            joiner.add(
                    "DE" + field
            );
        }


        return joiner.toString();
    }


    /*
     * =========================================================
     * SUBCAMPOS PRESENTES
     * =========================================================
     */

    private static String join(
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