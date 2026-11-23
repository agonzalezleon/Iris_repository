package com.iris.model;

public final class OperationClassifier {

    private OperationClassifier() {
    }

    /**
     * Clasifica una AppOperation según lo recibido originalmente
     * desde el canal HPDH.
     *
     * Reglas:
     *
     * COMPRA:
     *   HPDH MTI = 0200
     *   P3 inicia en 00
     *
     * ANULACIÓN:
     *   HPDH MTI = 0200
     *   P3 inicia en 02
     *
     * REVERSO:
     *   HPDH MTI = 0400
     *
     * IMPORTANTE:
     *
     * Una anulación puede convertirse hacia Visa en un 0400,
     * pero sigue siendo VOID porque desde HPDH llegó como:
     *
     *   MTI = 0200
     *   P3  = 02....
     *
     * Un REVERSAL es una operación que ya llega desde
     * HPDH como MTI 0400.
     */
    public static OperationType classify(
            AppOperation operation
    ) {

        if (operation == null) {
            return OperationType.OTHER;
        }

        /*
         * La clasificación se hace usando exclusivamente
         * el REQUEST HPDH de esta correlationId.
         */
        AppMessage hpdhRequest =
                operation
                        .messages()
                        .stream()
                        .filter(
                                message ->
                                        "HPDH".equals(
                                                message.protocol()
                                        )
                                                &&
                                                message.direction()
                                                        == AppMessage.Direction.REQUEST
                        )
                        .findFirst()
                        .orElse(null);


        if (hpdhRequest == null) {
            return OperationType.OTHER;
        }


        /*
         * MTI HPDH.
         */
        String mti =
                fieldValue(
                        hpdhRequest,
                        "MTI"
                );


        /*
         * Processing Code HPDH.
         *
         * HpdhDecoder normalmente lo expone como P3.
         * Dejamos también P03 como compatibilidad.
         */
        String processingCode =
                fieldValue(
                        hpdhRequest,
                        "P3"
                );


        if (processingCode == null) {

            processingCode =
                    fieldValue(
                            hpdhRequest,
                            "P03"
                    );
        }


        /*
         * =====================================================
         * REVERSO ORIGINADO DESDE CANAL
         * =====================================================
         *
         * Ejemplo:
         *
         * HPDH
         * MTI = 0400
         *
         * Aunque pueda compartir P11 con la compra original,
         * sigue teniendo su propia correlationId y constituye
         * una operación independiente.
         */
        if ("0400".equals(mti)) {

            return OperationType.REVERSAL;
        }


        /*
         * =====================================================
         * OPERACIONES FINANCIERAS HPDH 0200
         * =====================================================
         */
        if ("0200".equals(mti)) {


            /*
             * =================================================
             * ANULACIÓN
             * =================================================
             *
             * Ejemplo:
             *
             * HPDH
             * MTI = 0200
             * P3  = 022000
             *
             * Transaction Type = 02
             *
             * Hacia Visa esta operación puede convertirse
             * posteriormente en MTI 0400.
             *
             * Eso NO convierte la AppOperation en REVERSAL.
             *
             * Desde el punto de vista de la jerarquía:
             *
             * COMPRA ORIGINAL
             * └── ANULACIÓN
             */
            if (
                    processingCode != null
                            &&
                            processingCode.startsWith(
                                    "02"
                            )
            ) {

                return OperationType.VOID;
            }


            /*
             * =================================================
             * COMPRA
             * =================================================
             *
             * Ejemplo:
             *
             * HPDH
             * MTI = 0200
             * P3  = 002000
             *
             * Transaction Type = 00
             */
            if (
                    processingCode != null
                            &&
                            processingCode.startsWith(
                                    "00"
                            )
            ) {

                return OperationType.PURCHASE;
            }
        }


        /*
         * Cualquier operación que todavía no tenga una
         * regla explícita permanece independiente y se
         * clasifica como OTHER.
         *
         * No inferimos el tipo usando P11, RRN o proximidad.
         */
        return OperationType.OTHER;
    }


    /**
     * Busca un campo dentro de los FieldNode ya decodificados
     * del mensaje.
     */
    private static String fieldValue(
            AppMessage message,
            String fieldId
    ) {

        if (
                message == null
                        ||
                        message.fields() == null
        ) {

            return null;
        }


        for (
                FieldNode field :
                message.fields()
        ) {

            String value =
                    findFieldValue(
                            field,
                            fieldId
                    );


            if (value != null) {
                return value;
            }
        }


        return null;
    }


    /**
     * Búsqueda recursiva.
     *
     * Permite localizar un campo aunque en el futuro quede
     * contenido dentro de otro FieldNode.
     */
    private static String findFieldValue(
            FieldNode field,
            String fieldId
    ) {

        if (field == null) {
            return null;
        }


        if (
                fieldId.equalsIgnoreCase(
                        field.id()
                )
        ) {

            return field.value();
        }


        for (
                FieldNode child :
                field.children()
        ) {

            String value =
                    findFieldValue(
                            child,
                            fieldId
                    );


            if (value != null) {
                return value;
            }
        }


        return null;
    }
}