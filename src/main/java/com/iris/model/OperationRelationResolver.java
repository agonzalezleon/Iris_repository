package com.iris.model;

import java.util.ArrayList;
import java.util.List;

public final class OperationRelationResolver {

    private OperationRelationResolver() {
    }


    /**
     * Construye relaciones jerárquicas entre operaciones.
     *
     * La operación original siempre queda como padre:
     *
     * COMPRA ORIGINAL
     * ├── ANULACIÓN
     * └── REVERSO
     *
     * IMPORTANTE:
     *
     * Cada AppOperation conserva su propia correlationId.
     * Esta clase NO fusiona operaciones.
     */
    public static List<OperationRelation> resolve(
            List<AppOperation> operations
    ) {

        List<OperationRelation> relations =
                new ArrayList<>();


        if (
                operations == null
                        ||
                        operations.isEmpty()
        ) {

            return relations;
        }

        resolveRetransmissions(
                operations,
                relations
        );


        /*
         * =====================================================
         * IDENTIFICAR COMPRAS ORIGINALES
         * =====================================================
         */
        List<AppOperation> purchases =
                operations
                        .stream()
                        .filter(
                                operation ->
                                        OperationClassifier.classify(
                                                operation
                                        ) == OperationType.PURCHASE
                        )
                        .toList();


        /*
         * =====================================================
         * BUSCAR OPERACIONES DERIVADAS
         * =====================================================
         */
        for (AppOperation related : operations) {


            OperationType type =
                    OperationClassifier.classify(
                            related
                    );


            /*
             * Solo queremos relacionar:
             *
             * VOID
             * REVERSAL
             */
            if (
                    type != OperationType.VOID
                            &&
                            type != OperationType.REVERSAL
            ) {

                continue;
            }


            AppOperation original;

            if (type == OperationType.REVERSAL) {

                original =
                        findReversedOperation(
                                related,
                                operations,
                                relations
                        );

            } else {

                original =
                        findOriginalPurchase(
                                related,
                                purchases,
                                type
                        );

                if (
                        original == null
                                &&
                                type == OperationType.VOID
                ) {

                    original =
                            findOriginalPurchaseByP62(
                                    related,
                                    operations,
                                    relations
                            );
                }
            }

            if (original == null) {

                /*
                 * Si no existe evidencia suficiente,
                 * NO inventamos la relación.
                 */
                continue;
            }


            /*
             * Nunca relacionar una operación consigo misma.
             */
            if (
                    original.id().equals(
                            related.id()
                    )
            ) {

                continue;
            }


            OperationRelation.Type relationType =

                    type == OperationType.VOID
                            ? OperationRelation.Type.VOID
                            : OperationRelation.Type.REVERSAL;


            relations.add(
                    new OperationRelation(
                            original.id(),
                            related.id(),
                            relationType
                    )
            );
        }

        resolveLastTransactionInquiries(
                operations,
                relations
        );
        return List.copyOf(
                relations
        );
    }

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

    private static void resolveRetransmissions(
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) {

        for (int currentIndex = 0;
             currentIndex < operations.size();
             currentIndex++) {

            AppOperation current =
                    operations.get(currentIndex);

            AppMessage currentRequest =
                    hpdhRequest(current);

            if (currentRequest == null) {
                continue;
            }

            String currentMti =
                    fieldValue(
                            currentRequest,
                            "MTI"
                    );

            String currentAmount =
                    fieldValue(
                            currentRequest,
                            "P4"
                    );

            String currentRaw =
                    currentRequest.raw();

            if (
                    currentMti == null
                            ||
                            currentAmount == null
                            ||
                            currentRaw == null
                            ||
                            currentRaw.isBlank()
                            ||
                            current.de11() == null
                            ||
                            current.terminal() == null
            ) {

                continue;
            }

            /*
             * Se revisan únicamente las operaciones anteriores.
             *
             * La primera coincidencia cronológica se considera
             * el intento original.
             */
            for (int originalIndex = 0;
                 originalIndex < currentIndex;
                 originalIndex++) {

                AppOperation original =
                        operations.get(originalIndex);

                AppMessage originalRequest =
                        hpdhRequest(original);

                if (originalRequest == null) {
                    continue;
                }

                String originalMti =
                        fieldValue(
                                originalRequest,
                                "MTI"
                        );

                String originalAmount =
                        fieldValue(
                                originalRequest,
                                "P4"
                        );

                String originalRaw =
                        originalRequest.raw();

                boolean sameTransaction =
                        same(
                                originalMti,
                                currentMti
                        )
                                &&
                                same(
                                        original.terminal(),
                                        current.terminal()
                                )
                                &&
                                same(
                                        original.de11(),
                                        current.de11()
                                )
                                &&
                                same(
                                        originalAmount,
                                        currentAmount
                                )
                                &&
                                same(
                                        originalRaw,
                                        currentRaw
                                );

                if (!sameTransaction) {
                    continue;
                }

                /*
                 * Cada intento conserva su correlationId.
                 * Solo se crea la relación.
                 */
                if (
                        original.id().equals(
                                current.id()
                        )
                ) {

                    continue;
                }

                relations.add(
                        new OperationRelation(
                                original.id(),
                                current.id(),
                                OperationRelation.Type.RETRANSMISSION
                        )
                );

                /*
                 * La primera coincidencia es el intento original.
                 * No relacionamos la retransmisión con todos los
                 * intentos anteriores.
                 */
                break;
            }
        }
    }

    private static AppOperation retransmissionRoot(
            AppOperation operation,
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) {

        if (operation == null) {
            return null;
        }

        AppOperation current =
                operation;

        while (true) {

            OperationRelation parentRelation =
                    null;

            for (OperationRelation relation : relations) {

                if (
                        relation.type()
                                == OperationRelation.Type.RETRANSMISSION
                                &&
                                relation.relatedOperationId()
                                        .equals(
                                                current.id()
                                        )
                ) {

                    parentRelation =
                            relation;

                    break;
                }
            }

            if (parentRelation == null) {
                return current;
            }

            AppOperation parent =
                    null;

            for (AppOperation candidate : operations) {

                if (
                        candidate.id()
                                .equals(
                                        parentRelation.originalOperationId()
                                )
                ) {

                    parent =
                            candidate;

                    break;
                }
            }

            if (parent == null) {
                return current;
            }

            current =
                    parent;
        }
    }


    private static void resolveLastTransactionInquiries(
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) {

        for (int inquiryIndex = 0;
             inquiryIndex < operations.size();
             inquiryIndex++) {

            AppOperation inquiry =
                    operations.get(inquiryIndex);

            /*
             * Si esta operación ya es una retransmisión,
             * no creamos también una relación directa
             * de consulta de última transacción.
             *
             * La relación funcional se crea únicamente
             * para el primer intento de la consulta.
             */
            boolean isRetransmission = false;

            for (OperationRelation relation : relations) {

                if (
                        relation.type()
                                == OperationRelation.Type.RETRANSMISSION
                                &&
                                relation.relatedOperationId()
                                        .equals(
                                                inquiry.id()
                                        )
                ) {

                    isRetransmission = true;
                    break;
                }
            }

            if (isRetransmission) {
                continue;
            }

            AppMessage inquiryRequest =
                    hpdhRequest(inquiry);

            if (inquiryRequest == null) {
                continue;
            }

            String inquiryMti =
                    fieldValue(
                            inquiryRequest,
                            "MTI"
                    );

            String inquiryP3 =
                    fieldValue(
                            inquiryRequest,
                            "P3"
                    );

            String inquiryP62 =
                    fieldValue(
                            inquiryRequest,
                            "P62"
                    );

            /*
             * Consulta de última transacción:
             *
             * MTI = 0100
             * P3 inicia por 25
             */
            if (
                    !"0100".equals(inquiryMti)
                            ||
                            inquiryP3 == null
                            ||
                            !inquiryP3.startsWith("25")
            ) {

                continue;
            }

            if (
                    inquiryP62 == null
                            ||
                            inquiryP62.isBlank()
                            ||
                            inquiry.de11() == null
                            ||
                            inquiry.terminal() == null
            ) {

                continue;
            }

            AppOperation matchedRoot =
                    null;

            /*
             * Recorremos hacia atrás.
             *
             * Así buscamos la operación lógica anterior
             * más reciente que tenga los mismos controles.
             */
            for (int candidateIndex = inquiryIndex - 1;
                 candidateIndex >= 0;
                 candidateIndex--) {

                AppOperation candidate =
                        operations.get(candidateIndex);

                AppOperation candidateRoot =
                        retransmissionRoot(
                                candidate,
                                operations,
                                relations
                        );

                if (candidateRoot == null) {
                    continue;
                }

                /*
                 * No evaluar varias veces la misma raíz
                 * cuando candidate pertenece a un grupo
                 * de retransmisiones.
                 */
                if (
                        matchedRoot != null
                                &&
                                matchedRoot.id()
                                        .equals(
                                                candidateRoot.id()
                                        )
                ) {

                    continue;
                }

                AppMessage candidateRequest =
                        hpdhRequest(candidateRoot);

                if (candidateRequest == null) {
                    continue;
                }

                String candidateMti =
                        fieldValue(
                                candidateRequest,
                                "MTI"
                        );

                String candidateP3 =
                        fieldValue(
                                candidateRequest,
                                "P3"
                        );

                String candidateP62 =
                        fieldValue(
                                candidateRequest,
                                "P62"
                        );

                /*
                 * Una consulta anterior no puede ser
                 * la operación consultada.
                 */
                boolean candidateIsInquiry =
                        "0100".equals(candidateMti)
                                &&
                                candidateP3 != null
                                &&
                                candidateP3.startsWith("25");

                if (candidateIsInquiry) {
                    continue;
                }

                boolean sameReferencedTransaction =
                        same(
                                candidateRoot.terminal(),
                                inquiry.terminal()
                        )
                                &&
                                same(
                                        candidateRoot.de11(),
                                        inquiry.de11()
                                )
                                &&
                                same(
                                        candidateP62,
                                        inquiryP62
                                );

                if (!sameReferencedTransaction) {
                    continue;
                }

                matchedRoot =
                        candidateRoot;

                break;
            }

            if (matchedRoot == null) {
                continue;
            }

            relations.add(
                    new OperationRelation(
                            matchedRoot.id(),
                            inquiry.id(),
                            OperationRelation.Type.LAST_TRANSACTION_INQUIRY
                    )
            );
        }
    }
    /**
     * Intenta localizar la compra original.
     *
     * IMPORTANTE:
     *
     * La correlationId NO tiene que ser igual.
     *
     * Ejemplo:
     *
     * Compra:
     *   CID = C1
     *   P11 = A
     *
     * Anulación:
     *   CID = C2
     *   P11 = B
     *
     * Visa 0400 de la anulación:
     *   DE11 = A
     *
     *
     * Para REVERSAL originado desde canal:
     *
     * Compra:
     *   CID = C1
     *   P11 = A
     *
     * Reverso:
     *   CID = C3
     *   P11 = A
     */

    private static AppOperation findReversedOperation(
            AppOperation reversal,
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) {

        AppMessage reversalRequest =
                hpdhRequest(reversal);

        if (reversalRequest == null) {
            return null;
        }

        String reversalMti =
                fieldValue(
                        reversalRequest,
                        "MTI"
                );

        String reversalP3 =
                fieldValue(
                        reversalRequest,
                        "P3"
                );

        if (
                !"0400".equals(reversalMti)
                        ||
                        reversalP3 == null
                        ||
                        reversalP3.length() < 2
        ) {

            return null;
        }

        String reversedTransactionType =
                reversalP3.substring(
                        0,
                        2
                );

        List<AppOperation> candidates =
                new ArrayList<>();

        for (AppOperation operation : operations) {

            if (operation.id().equals(reversal.id())) {
                break;
            }

            AppOperation root =
                    retransmissionRoot(
                            operation,
                            operations,
                            relations
                    );

            if (root == null) {
                continue;
            }

            boolean alreadyAdded = false;

            for (AppOperation candidate : candidates) {

                if (candidate.id().equals(root.id())) {

                    alreadyAdded = true;
                    break;
                }
            }

            if (alreadyAdded) {
                continue;
            }

            AppMessage candidateRequest =
                    hpdhRequest(root);

            if (candidateRequest == null) {
                continue;
            }

            String candidateMti =
                    fieldValue(
                            candidateRequest,
                            "MTI"
                    );

            String candidateP3 =
                    fieldValue(
                            candidateRequest,
                            "P3"
                    );

            if (
                    candidateP3 == null
                            ||
                            candidateP3.length() < 2
                            ||
                            "0400".equals(candidateMti)
            ) {

                continue;
            }

            String candidateTransactionType =
                    candidateP3.substring(
                            0,
                            2
                    );

            if (
                    !same(
                            reversedTransactionType,
                            candidateTransactionType
                    )
            ) {

                continue;
            }

            if (
                    !same(
                            root.de11(),
                            reversal.de11()
                    )
            ) {

                continue;
            }

            if (
                    !compatible(
                            root.terminal(),
                            reversal.terminal()
                    )
            ) {

                continue;
            }

            candidates.add(root);
        }

        return candidates.size() == 1
                ? candidates.get(0)
                : null;
    }

    private static AppOperation findOriginalPurchaseByP62(
            AppOperation voidOperation,
            List<AppOperation> operations,
            List<OperationRelation> relations
    ) {

        AppMessage voidRequest =
                hpdhRequest(
                        voidOperation
                );

        if (voidRequest == null) {
            return null;
        }

        String voidP62 =
                fieldValue(
                        voidRequest,
                        "P62"
                );

        if (
                voidP62 == null
                        ||
                        voidP62.isBlank()
        ) {

            return null;
        }

        List<AppOperation> candidates =
                new ArrayList<>();

        for (AppOperation operation : operations) {

            if (
                    operation.id().equals(
                            voidOperation.id()
                    )
            ) {

                break;
            }

            if (
                    OperationClassifier.classify(
                            operation
                    ) != OperationType.PURCHASE
            ) {

                continue;
            }

            AppOperation root =
                    retransmissionRoot(
                            operation,
                            operations,
                            relations
                    );

            if (root == null) {
                continue;
            }

            boolean alreadyAdded =
                    false;

            for (AppOperation candidate : candidates) {

                if (
                        candidate.id().equals(
                                root.id()
                        )
                ) {

                    alreadyAdded =
                            true;

                    break;
                }
            }

            if (alreadyAdded) {
                continue;
            }

            AppMessage purchaseRequest =
                    hpdhRequest(
                            root
                    );

            if (purchaseRequest == null) {
                continue;
            }

            String purchaseP62 =
                    fieldValue(
                            purchaseRequest,
                            "P62"
                    );

            if (
                    !same(
                            purchaseP62,
                            voidP62
                    )
            ) {

                continue;
            }

            candidates.add(
                    root
            );
        }

        return candidates.size() == 1
                ? candidates.get(0)
                : null;
    }

    private static AppOperation findOriginalPurchase(
            AppOperation related,
            List<AppOperation> purchases,
            OperationType relatedType
    ) {

        /*
         * =====================================================
         * 1. REVERSO
         * =====================================================
         *
         * Para reversos originados desde canal sabemos
         * que puede conservarse el P11 de la compra original.
         *
         * Aun así exigimos controles adicionales cuando
         * estén disponibles.
         */
        if (relatedType == OperationType.REVERSAL) {


            AppOperation match =
                    uniquePurchaseByStanAndControls(
                            related,
                            purchases
                    );


            if (match != null) {
                return match;
            }
        }


        /*
         * =====================================================
         * 2. ANULACIÓN
         * =====================================================
         *
         * La anulación HPDH puede tener un P11 diferente.
         *
         * Por eso NO intentamos relacionarla simplemente
         * mediante:
         *
         * related.de11() == purchase.de11()
         *
         * Primero buscamos el DE11 de la trama Visa 0400
         * perteneciente a la misma correlationId de la
         * anulación.
         */
        if (relatedType == OperationType.VOID) {


            String originalStan =
                    visaRequestDe11(
                            related
                    );


            if (originalStan != null) {


                AppOperation match =
                        uniquePurchaseByOriginalStanAndControls(
                                related,
                                purchases,
                                originalStan
                        );


                if (match != null) {
                    return match;
                }
            }
        }


        /*
         * =====================================================
         * 3. SIN EVIDENCIA SUFICIENTE
         * =====================================================
         */

        return null;
    }


    /**
     * REVERSAL:
     *
     * busca una compra cuyo P11 sea igual al P11
     * del reverso.
     */
    private static AppOperation uniquePurchaseByStanAndControls(
            AppOperation related,
            List<AppOperation> purchases
    ) {

        List<AppOperation> candidates =
                new ArrayList<>();


        for (AppOperation purchase : purchases) {


            if (
                    purchase.id().equals(
                            related.id()
                    )
            ) {

                continue;
            }


            if (
                    !same(
                            purchase.de11(),
                            related.de11()
                    )
            ) {

                continue;
            }


            /*
             * Terminal es un control adicional fuerte
             * cuando está disponible.
             */
            if (
                    !compatible(
                            purchase.terminal(),
                            related.terminal()
                    )
            ) {

                continue;
            }


            candidates.add(
                    purchase
            );
        }


        /*
         * Solo relacionamos automáticamente
         * cuando queda UNA compra candidata.
         */
        return candidates.size() == 1
                ? candidates.get(0)
                : null;
    }


    /**
     * VOID:
     *
     * El DE11 del Visa 0400 puede ser el STAN
     * de la compra original.
     */
    private static AppOperation uniquePurchaseByOriginalStanAndControls(
            AppOperation related,
            List<AppOperation> purchases,
            String originalStan
    ) {

        List<AppOperation> candidates =
                new ArrayList<>();


        for (AppOperation purchase : purchases) {


            if (
                    purchase.id().equals(
                            related.id()
                    )
            ) {

                continue;
            }


            if (
                    !same(
                            purchase.de11(),
                            originalStan
                    )
            ) {

                continue;
            }


            /*
             * Control auxiliar.
             */
            if (
                    !compatible(
                            purchase.terminal(),
                            related.terminal()
                    )
            ) {

                continue;
            }


            candidates.add(
                    purchase
            );
        }


        return candidates.size() == 1
                ? candidates.get(0)
                : null;
    }


    /**
     * Extrae el DE11 del REQUEST VISA perteneciente
     * a la operación.
     *
     * En una anulación transformada:
     *
     * HPDH
     *   P11 = B
     *
     * VISA 0400
     *   DE11 = A
     *
     * A es el candidato a STAN de la compra original.
     */
    private static String visaRequestDe11(
            AppOperation operation
    ) {

        AppMessage visaRequest =
                operation
                        .messages()
                        .stream()
                        .filter(
                                message ->
                                        "VISA".equals(
                                                message.protocol()
                                        )
                                                &&
                                                message.direction()
                                                        == AppMessage.Direction.REQUEST
                        )
                        .findFirst()
                        .orElse(null);


        if (visaRequest == null) {
            return null;
        }


        /*
         * Comprobamos que realmente sea un 0400.
         *
         * No queremos utilizar el DE11 de cualquier
         * Request Visa como referencia de operación original.
         */
        String mti =
                fieldValue(
                        visaRequest,
                        "MTI"
                );


        if (!"0400".equals(mti)) {
            return null;
        }


        String de11 =
                fieldValue(
                        visaRequest,
                        "DE11"
                );


        /*
         * Compatibilidad por si el decoder
         * utiliza simplemente "11".
         */
        if (de11 == null) {

            de11 =
                    fieldValue(
                            visaRequest,
                            "11"
                    );
        }


        return de11;
    }


    /**
     * Busca un FieldNode por ID.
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


        for (FieldNode field : message.fields()) {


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
     * Búsqueda recursiva dentro del árbol de campos.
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


        for (FieldNode child : field.children()) {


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


    /**
     * Igualdad estricta cuando ambos valores existen.
     */
    private static boolean same(
            String a,
            String b
    ) {

        return a != null
                &&
                b != null
                &&
                a.equals(b);
    }


    /**
     * Control auxiliar.
     *
     * Si alguno de los valores no está disponible,
     * no descartamos el candidato únicamente por eso.
     *
     * Pero si ambos existen deben ser iguales.
     */
    private static boolean compatible(
            String a,
            String b
    ) {

        if (
                a == null
                        ||
                        b == null
                        ||
                        a.isBlank()
                        ||
                        b.isBlank()
        ) {

            return true;
        }


        return a.equals(
                b
        );
    }
}
