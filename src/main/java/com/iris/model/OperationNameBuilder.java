package com.iris.model;

import java.util.ArrayList;
import java.util.List;

public final class OperationNameBuilder {

    private OperationNameBuilder() {
    }


    /*
     * =========================================================
     * NOMBRE CORTO
     * =========================================================
     *
     * Uso:
     *
     * Coincidencias
     * Casos seleccionados
     *
     * Ejemplos:
     *
     * Compra
     * Anulación
     * Reverso
     * Avance
     * Ajuste de compra
     */
    public static String shortName(
            AppOperation operation
    ) {

        AppMessage hpdhRequest =
                hpdhRequest(operation);


        if (hpdhRequest == null) {
            return fallbackShortName(operation);
        }


        String mti =
                fieldValue(
                        hpdhRequest,
                        "MTI"
                );


        String p3 =
                fieldValue(
                        hpdhRequest,
                        "P3"
                );

        // MENSAJES ADMINISTRATIVOS

        if ("0800".equals(mti)) {

            if (
                    p3 != null
                            &&
                            p3.startsWith("92")
            ) {

                return "Logon";
            }

            if (
                    p3 != null
                            &&
                            p3.startsWith("99")
            ) {

                return "Echo Test";
            }

            return "Mensaje administrativo";
        }

        // CONSULTA DE ULTIMA TRANSACCION
// MTI = 0100
// P3 posiciones 1-2 = 25

        if (
                "0100".equals(mti)
                        &&
                        p3 != null
                        &&
                        p3.startsWith("25")
        ) {

            return "Consulta última transacción";
        }

        /*
         * REVERSO originado desde canal.
         */
        if ("0400".equals(mti)) {

            return "Reverso";
        }


        if (p3 == null || p3.length() < 2) {

            return fallbackShortName(operation);
        }


        return transactionName(
                p3.substring(0, 2)
        );
    }


    /*
     * =========================================================
     * NOMBRE COMPLETO
     * =========================================================
     *
     * Uso:
     *
     * Recuadro superior del caso seleccionado.
     *
     * Ejemplo:
     *
     * Compra POS · Crédito · Chip · Con PIN · DCC · IVA
     */
    public static String fullName(
            AppOperation operation
    ) {

        AppMessage hpdhRequest =
                hpdhRequest(operation);


        if (hpdhRequest == null) {

            return shortName(operation);
        }


        List<String> parts =
                new ArrayList<>();


        String mti =
                fieldValue(
                        hpdhRequest,
                        "MTI"
                );


        String p3 =
                fieldValue(
                        hpdhRequest,
                        "P3"
                );


        String p22 =
                fieldValue(
                        hpdhRequest,
                        "P22"
                );


        String p25 =
                fieldValue(
                        hpdhRequest,
                        "P25"
                );

        String p42 =
                fieldValue(
                        hpdhRequest,
                        "P42"
                );


        /*
         * =====================================================
         * TIPO DE OPERACIÓN
         * =====================================================
         */

        String operationName;

        String transactionType =
                p3 != null && p3.length() >= 2
                        ? p3.substring(0, 2)
                        : null;


        /*
         * MENSAJES ADMINISTRATIVOS
         */
        // CONSULTA DE ULTIMA TRANSACCION
// MTI = 0100
// P3 posiciones 1-2 = 25

        if (
                "0100".equals(mti)
                        &&
                        "25".equals(transactionType)
        ) {

            operationName =
                    "Consulta última transacción";

        } else if ("0800".equals(mti)) {
            if ("92".equals(transactionType)) {

                operationName =
                        "Network management Logon";

            } else if ("99".equals(transactionType)) {

                operationName =
                        "Network management Echo Test";

            } else {

                operationName =
                        "Mensaje administrativo";
            }


            /*
             * REVERSOS
             *
             * P3 conserva el tipo de la operación original.
             * Reutilizamos transactionName() para no limitar
             * los reversos solamente a compra o avance.
             */
        } else if ("0400".equals(mti)) {

            if (transactionType != null) {

                String originalOperation =
                        transactionName(
                                transactionType
                        );

                operationName =
                        "Reverso de "
                                + originalOperation.toLowerCase();

            } else {

                operationName =
                        "Reverso";
            }


            /*
             * ANULACIÓN DE COMPRA
             */
        } else if (
                "0200".equals(mti)
                        &&
                        "02".equals(transactionType)
        ) {

            operationName =
                    "Anulación de compra";


            /*
             * RESTO DE OPERACIONES
             */
        } else if (transactionType != null) {

            operationName =
                    transactionName(
                            transactionType
                    );


            /*
             * FALLBACK
             */
        } else {

            operationName =
                    fallbackShortName(
                            operation
                    );
        }

        addUnique(
                parts,
                operationName
        );

        /*
         * =====================================================
         * P25
         * =====================================================
         *
         * P25=00 no se menciona porque corresponde al
         * contexto normal Datáfono / ATM.
         */

        if (
                p25 != null
                        &&
                        p25.length() >= 2
        ) {

            String condition =
                    conditionName(
                            p25.substring(
                                    0,
                                    2
                            )
                    );


            if (condition != null) {

                addUnique(
                        parts,
                        condition
                );
            }
        }
        /*
         * =====================================================
         * TIPO DE CUENTA
         * =====================================================
         *
         * P3:
         *
         * 1-2 = tipo transacción
         * 3-4 = tipo cuenta
         */

        if (
                p3 != null
                        &&
                        p3.length() >= 4
        ) {

            String account =
                    accountName(
                            p3.substring(
                                    2,
                                    4
                            )
                    );


            /*
             * Cuenta no especificada = no aporta
             * información útil al nombre.
             */
            if (
                    account != null
                            &&
                            !"Cuenta no especificada"
                                    .equals(account)
            ) {

                addUnique(
                        parts,
                        account
                );
            }
        }


        /*
         * =====================================================
         * MODO DE ENTRADA
         * =====================================================
         *
         * P22:
         *
         * 1-2 = modo entrada
         * 3   = capacidad PIN
         *
         * La posición 3 NO determina si realmente
         * hubo PIN.
         *
         * Para "Con PIN" usamos P52.
         */

        if (
                p22 != null
                        &&
                        p22.length() >= 3
        ) {

            String entryMode =
                    entryModeName(
                            p22.substring(
                                    0,
                                    3
                            )
                    );


            if (entryMode != null) {

                addUnique(
                        parts,
                        entryMode
                );
            }
        }


        /*
         * =====================================================
         * PIN
         * =====================================================
         *
         * Regla:
         *
         * P52 presente -> "Con PIN"
         *
         * P52 ausente -> no mencionar nada.
         */

        if (
                hasMeaningfulField(
                        hpdhRequest,
                        "P52"
                )
        ) {

            addUnique(
                    parts,
                    "Con PIN"
            );
        }

        /*
         * =====================================================
         * DCC
         * =====================================================
         *
         * Si dentro de P63 existe Token QD.
         */

        FieldNode qd =
                findField(
                        hpdhRequest,
                        "QD"
                );


        if (
                qd != null
                        &&
                        hasMeaningfulValue(qd)
        ) {

            addUnique(
                    parts,
                    "DCC"
            );
        }


        /*
         * =====================================================
         * PROPINA
         * =====================================================
         *
         * P54 solo provoca "Propina" si contiene
         * un valor numérico diferente de cero.
         */

        FieldNode p54 =
                findField(
                        hpdhRequest,
                        "P54"
                );


        if (
                p54 != null
                        &&
                        containsNonZeroNumericValue(
                                p54
                        )
        ) {

            /*
             * Evitar:
             *
             * Compra cashback o propina · Propina
             */
            if (
                    !operationName
                            .toLowerCase()
                            .contains(
                                    "propina"
                            )
            ) {

                addUnique(
                        parts,
                        "Propina"
                );
            }
        }


        FieldNode p48 =
                findField(
                        hpdhRequest,
                        "P48"
                );

        if (p48 != null) {

            List<String> activeTaxes =
                    new ArrayList<>();


            FieldNode iva =
                    directChild(
                            p48,
                            "IVA"
                    );

            if (
                    iva != null
                            &&
                            numericValueIsNonZero(
                                    iva.value()
                            )
            ) {

                activeTaxes.add(
                        "IVA"
                );
            }


            FieldNode devolucionIva =
                    directChild(
                            p48,
                            "Devolución IVA"
                    );

            if (
                    devolucionIva != null
                            &&
                            numericValueIsNonZero(
                                    devolucionIva.value()
                            )
            ) {

                activeTaxes.add(
                        "Devolución IVA"
                );
            }


            FieldNode iac =
                    directChild(
                            p48,
                            "IAC"
                    );

            if (
                    iac != null
                            &&
                            numericValueIsNonZero(
                                    iac.value()
                            )
            ) {

                activeTaxes.add(
                        "IAC"
                );
            }


            /*
             * Si están activos los tres impuestos,
             * no enumeramos cada uno.
             */
            if (activeTaxes.size() == 3) {

                addUnique(
                        parts,
                        "Con impuestos"
                );

            } else {

                /*
                 * Si hay uno o dos, indicamos exactamente cuáles.
                 */
                for (String tax : activeTaxes) {

                    addUnique(
                            parts,
                            tax
                    );
                }
            }
        }

        // COMERCIO AGREGADOR
//
// Si P63 fue identificado por HpdhDecoder
// con la estructura AGGREGATOR,
// agregamos la característica al nombre del caso.

        /*
         * =====================================================
         * COMERCIO AGREGADOR
         * =====================================================
         *
         * P63:
         *
         * Agregador
         * └─ Flag agregador = A
         *
         * Si el Flag agregador contiene A,
         * identificamos el caso como Comercio Agregador.
         */

        FieldNode p63 =
                findField(
                        hpdhRequest,
                        "P63"
                );

        if (p63 != null) {

            FieldNode aggregatorFlag =
                    findFieldByName(
                            p63,
                            "Flag agregador"
                    );

            if (
                    aggregatorFlag != null
                            &&
                            "A".equals(
                                    aggregatorFlag.value()
                            )
            ) {

                addUnique(
                        parts,
                        "Comercio Agregador"
                );
            }
        }

        /*
         * CUOTAS
         *
         * P42 posiciones 1-2:
         *
         * 00 = no mencionar
         * 01 = no mencionar
         * 02 o mayor = "A cuotas"
         *
         * "A cuotas" siempre queda al final del nombre.
         */
        if (
                p42 != null
                        &&
                        p42.length() >= 2
        ) {

            String installments =
                    p42.substring(
                            0,
                            2
                    );

            try {

                int installmentsNumber =
                        Integer.parseInt(
                                installments
                        );

                if (installmentsNumber > 1) {

                    addUnique(
                            parts,
                            "A cuotas"
                    );
                }

            } catch (NumberFormatException ignored) {

                /*
                 * Si las primeras dos posiciones no son numéricas,
                 * no inferimos cuotas.
                 */
            }
        }

        /*
         * =====================================================
         * AUTORIZACIÓN PARCIAL
         * =====================================================
         *
         * Si la Data de P61 contiene 011,
         * el caso se identifica como Autorización Parcial.
         *
         * No se validan Total len ni Data len.
         * Solo se usa la Data de P61 para identificar el caso.
         *
         * Se agrega al final del nombre.
         */

        FieldNode p61 =
                findField(
                        hpdhRequest,
                        "P61"
                );

        if (p61 != null) {

            FieldNode partialAuthorizationData =
                    directChild(
                            p61,
                            "Data"
                    );

            if (
                    partialAuthorizationData != null
                            &&
                            "011".equals(
                                    partialAuthorizationData.value()
                            )
            ) {

                addUnique(
                        parts,
                        "Autorización Parcial"
                );
            }
        }

        return String.join(
                " · ",
                parts
        );
    }

    /*
     * =========================================================
     * REQUEST HPDH
     * =========================================================
     */

    private static AppMessage hpdhRequest(
            AppOperation operation
    ) {

        if (operation == null) {
            return null;
        }


        return operation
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
    }


    /*
     * =========================================================
     * TIPO TRANSACCIÓN P3
     * =========================================================
     */

    private static String transactionName(
            String code
    ) {

        return switch (code) {

            case "00" ->
                    "Compra";

            case "01" ->
                    "Avance";

            case "02" ->
                    "Anulación";

            case "09" ->
                    "Compra cashback o propina";

            case "14" ->
                    "Ajuste de avance";

            case "20" ->
                    "Anulación";

            case "22" ->
                    "Ajuste de compra";

            case "26" ->
                    "Original Credit";

            case "31" ->
                    "Consulta de saldo";

            case "80" ->
                    "Venta no presente";

            case "81" ->
                    "Verificación de tarjeta";

            case "89" ->
                    "Consulta de costo";

            case "96" ->
                    "Cambio PIN";

            default ->
                    "Operación " + code;
        };
    }


    /*
     * =========================================================
     * CUENTA P3 posiciones 3-4
     * =========================================================
     */

    private static String accountName(
            String code
    ) {

        return switch (code) {

            case "00" ->
                    "Cuenta no especificada";

            case "10" ->
                    "Ahorros";

            case "20" ->
                    "Corriente";

            case "30" ->
                    "Crédito";

            default ->
                    null;
        };
    }


    /*
     * =========================================================
     * P22
     * =========================================================
     */

    private static String entryModeName(
            String code
    ) {

        return switch (code) {

            case "001" ->
                    "Manual";

            case "002" ->
                    "Banda";

            case "003" ->
                    "QR";

            case "005" ->
                    "Chip";

            case "007" ->
                    "Contactless";

            case "010" ->
                    "Credential on File";

            case "080" ->
                    "Fallback";

            case "090" ->
                    "Banda magnética";

            case "091" ->
                    "Contactless Banda";

            default ->
                    null;
        };
    }


    /*
     * =========================================================
     * P25
     * =========================================================
     */

    private static String conditionName(
            String code
    ) {

        return switch (code) {

            /*
             * Datáfono / ATM:
             * contexto normal, no se incorpora al nombre.
             */
            case "00" ->
                    "POS";

            case "01" ->
                    "Transacción de voz";

            case "05" ->
                    "Tarjeta no presente";

            case "06" ->
                    "Preautorización";

            case "08" ->
                    "Pago recurrente";

            case "15" ->
                    "Pago de facturas / Corresponsal";

            case "51" ->
                    "Verificación de tarjeta";

            case "59" ->
                    "Comercio electrónico";

            default ->
                    null;
        };
    }


    /*
     * =========================================================
     * IMPUESTOS
     * =========================================================
     */

    private static void addTaxIfNonZero(
            List<String> parts,
            FieldNode taxes,
            String fieldId,
            String label
    ) {

        FieldNode field =
                findField(
                        taxes,
                        fieldId
                );


        if (field == null) {
            return;
        }


        if (
                containsNonZeroNumericValue(
                        field
                )
        ) {

            addUnique(
                    parts,
                    label
            );
        }
    }


    /*
     * =========================================================
     * DETECTAR VALOR NUMÉRICO > 0
     * =========================================================
     */

    private static boolean containsNonZeroNumericValue(
            FieldNode field
    ) {

        if (field == null) {
            return false;
        }


        if (
                numericValueIsNonZero(
                        field.value()
                )
        ) {

            return true;
        }


        for (
                FieldNode child :
                field.children()
        ) {

            if (
                    containsNonZeroNumericValue(
                            child
                    )
            ) {

                return true;
            }
        }


        return false;
    }


    private static boolean numericValueIsNonZero(
            String value
    ) {

        if (
                value == null
                        ||
                        value.isBlank()
        ) {

            return false;
        }


        /*
         * Quitamos cualquier carácter que no sea dígito.
         *
         * Así:
         *
         * 000000730000 -> true
         * 000000000000 -> false
         */
        String digits =
                value.replaceAll(
                        "[^0-9]",
                        ""
                );


        if (digits.isEmpty()) {
            return false;
        }


        for (
                int i = 0;
                i < digits.length();
                i++
        ) {

            if (
                    digits.charAt(i)
                            != '0'
            ) {

                return true;
            }
        }


        return false;
    }


    /*
     * =========================================================
     * CAMPO PRESENTE
     * =========================================================
     */

    private static boolean hasMeaningfulField(
            AppMessage message,
            String fieldId
    ) {

        FieldNode field =
                findField(
                        message,
                        fieldId
                );


        return field != null
                &&
                hasMeaningfulValue(
                        field
                );
    }


    private static boolean hasMeaningfulValue(
            FieldNode field
    ) {

        if (field == null) {
            return false;
        }


        if (
                field.value() != null
                        &&
                        !field.value()
                                .isBlank()
        ) {

            return true;
        }


        return !field
                .children()
                .isEmpty();
    }


    /*
     * =========================================================
     * BUSCAR FIELD NODE
     * =========================================================
     */

    private static FieldNode findField(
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

            FieldNode result =
                    findField(
                            field,
                            fieldId
                    );


            if (result != null) {
                return result;
            }
        }


        return null;
    }


    private static FieldNode findField(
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

            return field;
        }


        for (
                FieldNode child :
                field.children()
        ) {

            FieldNode result =
                    findField(
                            child,
                            fieldId
                    );


            if (result != null) {
                return result;
            }
        }


        return null;
    }


    /*
     * =========================================================
     * OBTENER VALOR
     * =========================================================
     */

    private static String fieldValue(
            AppMessage message,
            String fieldId
    ) {

        FieldNode field =
                findField(
                        message,
                        fieldId
                );


        return field == null
                ? null
                : field.value();
    }


    /*
     * =========================================================
     * EVITAR DUPLICADOS
     * =========================================================
     */

    private static void addUnique(
            List<String> parts,
            String value
    ) {

        if (
                value == null
                        ||
                        value.isBlank()
        ) {

            return;
        }


        if (
                !parts.contains(
                        value
                )
        ) {

            parts.add(
                    value
            );
        }
    }


    /*
     * =========================================================
     * FALLBACK
     * =========================================================
     */

    private static String fallbackShortName(
            AppOperation operation
    ) {

        OperationType type =
                OperationClassifier.classify(
                        operation
                );


        return switch (type) {

            case PURCHASE ->
                    "Compra";

            case VOID ->
                    "Anulación";

            case REVERSAL ->
                    "Reverso";

            case OTHER ->
                    "Operación";
        };
    }
    private static FieldNode directChild(
            FieldNode parent,
            String fieldId
    ) {

        if (parent == null) {
            return null;
        }

        for (FieldNode child : parent.children()) {

            boolean matchesId =
                    fieldId.equalsIgnoreCase(
                            child.id()
                    );

            boolean matchesName =
                    fieldId.equalsIgnoreCase(
                            child.name()
                    );

            if (matchesId || matchesName) {
                return child;
            }
        }

        return null;
    }

    private static FieldNode findFieldByName(
            FieldNode field,
            String fieldName
    ) {

        if (field == null) {
            return null;
        }

        if (
                fieldName.equalsIgnoreCase(
                        field.name()
                )
        ) {
            return field;
        }

        for (FieldNode child : field.children()) {

            FieldNode result =
                    findFieldByName(
                            child,
                            fieldName
                    );

            if (result != null) {
                return result;
            }
        }

        return null;
    }
}