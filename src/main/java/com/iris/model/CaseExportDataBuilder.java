package com.iris.model;

public final class CaseExportDataBuilder {

    private CaseExportDataBuilder() {
    }


    public static CaseExportData build(
            AppOperation operation
    ) {

        if (operation == null) {
            return null;
        }


        /*
         * =====================================================
         * STAN
         * =====================================================
         *
         * AppOperation.de11() conserva como prioridad
         * el P11 de HPDH.
         */
        String stan =
                operation.de11();


        /*
         * =====================================================
         * NOMBRE COMPLETO
         * =====================================================
         *
         * Reutilizamos exactamente la misma lógica
         * utilizada por ÍRIS para nombrar el caso.
         */
        String fullName =
                OperationNameBuilder.fullName(
                        operation
                );


        /*
         * =====================================================
         * CORRELATION ID
         * =====================================================
         */
        String correlationId =
                operation.correlationId();


        /*
         * =====================================================
         * P37 HPDH
         * =====================================================
         *
         * Regla acordada:
         *
         * tomarlo EXCLUSIVAMENTE de:
         *
         * HPDH RESPONSE -> P37
         */
        AppMessage hpdhResponse =
                findMessage(
                        operation,
                        "HPDH",
                        AppMessage.Direction.RESPONSE
                );


        String hpdhP37 =
                fieldValue(
                        hpdhResponse,
                        "P37"
                );


        if (
                hpdhP37 == null
                        ||
                        hpdhP37.isBlank()
        ) {

            hpdhP37 =
                    "No encontrado";
        }


        /*
         * =====================================================
         * DE37 VISA
         * =====================================================
         *
         * Regla acordada:
         *
         * tomarlo EXCLUSIVAMENTE de:
         *
         * VISA REQUEST -> DE37
         */
        AppMessage issuerRequest =
                operation.messages()
                        .stream()
                        .filter(
                                message ->
                                        !"HPDH".equalsIgnoreCase(
                                                message.protocol()
                                        )
                                                &&
                                                message.direction()
                                                        == AppMessage.Direction.REQUEST
                        )
                        .findFirst()
                        .orElse(null);


        String issuerDe37;


        if (issuerRequest == null) {

            /*
             * No existe Request Visa dentro de esta
             * correlationId.
             *
             * No buscamos otra trama cercana.
             */
            issuerDe37 =
                    "No enviado al Issuer";

        } else {

            issuerDe37 =
                    fieldValue(
                            issuerRequest,
                            "DE37"
                    );


            /*
             * Compatibilidad por si VisaDecoder
             * utiliza solamente "37".
             */
            if (
                    issuerDe37 == null
                            ||
                            issuerDe37.isBlank()
            ) {

                issuerDe37 =
                        fieldValue(
                                issuerRequest,
                                "37"
                        );
            }


            if (
                    issuerDe37 == null
                            ||
                            issuerDe37.isBlank()
            ) {

                issuerDe37 =
                        "No encontrado";
            }
        }


        /*
         * =====================================================
         * RESULTADO
         * =====================================================
         */
        return new CaseExportData(
                stan,
                fullName,
                correlationId,
                hpdhP37,
                issuerDe37,
                operation
        );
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


    /*
     * =========================================================
     * BUSCAR VALOR DE CAMPO
     * =========================================================
     */

    private static String fieldValue(
            AppMessage message,
            String fieldId
    ) {

        if (message == null) {
            return null;
        }


        for (
                FieldNode field :
                message.fields()
        ) {

            String value =
                    fieldValue(
                            field,
                            fieldId
                    );


            if (value != null) {
                return value;
            }
        }


        return null;
    }


    /*
     * =========================================================
     * BÚSQUEDA RECURSIVA
     * =========================================================
     */

    private static String fieldValue(
            FieldNode field,
            String fieldId
    ) {

        if (field == null) {
            return null;
        }


        /*
         * Algunos nodos utilizan id.
         */
        boolean matchesId =
                fieldId.equalsIgnoreCase(
                        field.id()
                );


        /*
         * Otros nodos pueden utilizar name.
         *
         * Dejamos ambas posibilidades para evitar
         * el mismo problema que encontramos con P48.
         */
        boolean matchesName =
                fieldId.equalsIgnoreCase(
                        field.name()
                );


        if (
                matchesId
                        ||
                        matchesName
        ) {

            return field.value();
        }


        for (
                FieldNode child :
                field.children()
        ) {

            String value =
                    fieldValue(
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
