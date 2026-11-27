package com.iris.real;

import com.iris.decoder.*;
import com.iris.hpdh.*;
import com.iris.message.*;
import com.iris.model.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;



public final class RealProcessor {

 private static final Pattern STAN =
         Pattern.compile(
                 "\\\"systemsTraceAuditNumber\\\"\\s*:\\s*\\\"([0-9]+)\\\""
         );

 private static final Pattern RRN =
         Pattern.compile(
                 "(?:rrn=|\\\"retrievalReferenceNumber\\\"\\s*:\\s*\\\")([0-9]+)"
         );

 private static final Pattern TERM =
         Pattern.compile(
                 "(?:terminalId=|\\\"terminalIdentification\\\"\\s*:\\s*\\\")([^\\\", ]+)"
         );


 private final HpdhDecoder hd =
         new HpdhDecoder();

 private final VisaDecoder vd =
         new VisaDecoder();

 private final MastercardDecoder md =
         new MastercardDecoder();

 public RealDataset process(
         Path hpdh,
         List<Path> issuers,
         Path mark1,
         AtomicBoolean cancel
 ) throws Exception {

  Path visa = null;
  Path mastercard = null;

  if (issuers != null) {

   for (Path issuer : issuers) {

    if (issuer == null || issuer.getFileName() == null) {
     continue;
    }

    String fileName =
            issuer
                    .getFileName()
                    .toString()
                    .toLowerCase(Locale.ROOT);

    if (fileName.contains("mastercard")) {
     mastercard = issuer;
     continue;
    }

    if (fileName.contains("visa")) {
     visa = issuer;
    }
   }
  }

  /*
   * =====================================================
   * HPDH
   * =====================================================
   *
   * Cada transaction queda agrupada por correlationId.
   */

  Map<String, HpdhExtractionModel.Transaction> hmap =
          new LinkedHashMap<>();

  if (hpdh != null) {

   for (
           var transaction :
           new HpdhLogExtractor()
                   .extract(
                           hpdh,
                           cancel
                   )
   ) {

    hmap.put(
            transaction.correlationId(),
            transaction
    );
   }
  }


  /*
   * =====================================================
   * VISA
   * =====================================================
   *
   * También agrupado por correlationId.
   */

  Map<String, MessageExtraction> vmap =

          visa == null
                  ? Map.of()
                  : new VisaMessageExtractor()
                  .extract(
                          visa,
                          cancel
                  );

  Map<String, MessageExtraction> mmap =

          mastercard == null
                  ? Map.of()
                  : new MastercardMessageExtractor()
                  .extract(
                          mastercard,
                          cancel
                  );

  /*
   * =====================================================
   * CANCELACIÓN
   * =====================================================
   */

  if (cancel.get()) {

   return new RealDataset(
           List.of(),
           Map.of(),
           List.of(),
           "Cancelado"
   );
  }


  /*
   * =====================================================
   * EVIDENCIA VISA
   * =====================================================
   */

  Map<String, String> visaEvidence =

          visa == null
                  ? Map.of()
                  : readVisaEvidenceAll(
                  visa,
                  vmap.keySet(),
                  cancel
          );


  Map<String, String> mastercardEvidence =

          mastercard == null
                  ? Map.of()
                  : readMastercardEvidenceAll(
                  mastercard,
                  mmap.keySet(),
                  cancel
          );

  /*
   * =====================================================
   * TODAS LAS correlationId
   * =====================================================
   *
   * Una operación puede existir:
   *
   * - solamente HPDH;
   * - solamente Visa;
   * - HPDH + Visa.
   */

  Set<String> ids =
          new LinkedHashSet<>();


  ids.addAll(
          hmap.keySet()
  );

  ids.addAll(
          vmap.keySet()
  );

  ids.addAll(
          mmap.keySet()
  );

  Map<String, String> mark1Evidence =
          mark1 == null
                  ? Map.of()
                  : readMark1Evidence(
                          mark1,
                          ids,
                          cancel
                  );


  /*
   * =====================================================
   * CONSTRUIR OPERACIONES
   * =====================================================
   */

  List<AppOperation> ops =
          new ArrayList<>();


  for (String id : ids) {

   if (cancel.get()) {

    return new RealDataset(
            List.of(),
            Map.of(),
            List.of(),
            "Cancelado"
    );
   }


   /*
    * HPDH y Visa se unen por correlationId.
    *
    * NO por igualdad de P11/DE11.
    */
   var ht =
           hmap.get(id);

   var vt =
           vmap.get(id);

   var mt =
           mmap.get(id);

   List<AppMessage> msgs =
           new ArrayList<>();

   List<String> diag =
           new ArrayList<>();


   String evidenceH =
           "";

   String evidenceV =
           "";

   if (mt != null) {

    evidenceV =
            mastercardEvidence.getOrDefault(
                    id,
                    ""
            );
   }

   /*
    * El STAN/P11 visible de AppOperation
    * tendrá prioridad HPDH.
    *
    * Esto permite correctamente:
    *
    * ANULACIÓN:
    *
    * HPDH P11 = B
    * Visa DE11 = A
    *
    * AppOperation.de11 = B
    */
   String stan =
           null;

   String rrn =
           null;

   String term =
           null;


   /*
    * =================================================
    * HPDH
    * =================================================
    */

   if (ht != null) {

    StringBuilder evidence =
            new StringBuilder();


    for (var event : ht.events()) {

     evidence
             .append(
                     event.text()
             )
             .append(
                     System.lineSeparator()
             );


     if (stan == null) {

      stan =
              event.stan();
     }


     if (rrn == null) {

      rrn =
              event.rrn();
     }


     if (term == null) {

      term =
              event.terminal();
     }
    }


    evidenceH =
            evidence.toString();


    /*
     * HPDH REQUEST
     */

    for (var request : ht.requests()) {

     msgs.add(
             new AppMessage(
                     "HPDH",
                     AppMessage.Direction.REQUEST,
                     request.rawHex(),
                     hd.decode(
                             request.rawHex()
                     ),
                     request.timestamp(),
                     request.sourcePattern()
             )
     );
    }


    /*
     * HPDH RESPONSE
     */

    for (var response : ht.responses()) {

     msgs.add(
             new AppMessage(
                     "HPDH",
                     AppMessage.Direction.RESPONSE,
                     response.rawHex(),
                     hd.decode(
                             response.rawHex()
                     ),
                     response.timestamp(),
                     response.sourcePattern()
             )
     );
    }


    diag.addAll(
            ht.diagnostics()
    );
   }


   /*
    * =================================================
    * VISA
    * =================================================
    */

   if (vt != null) {

    /*
     * VISA REQUEST
     */

    for (var request : vt.requests()) {

     msgs.add(
             new AppMessage(
                     "VISA",
                     AppMessage.Direction.REQUEST,
                     request.rawHex(),
                     vd.decode(
                             request.rawHex()
                     ),
                     request.timestamp(),
                     request.note()
             )
     );
    }


    /*
     * VISA RESPONSE
     *
     * Incluye Financial Responses y Rejects.
     */

    for (var response : vt.responses()) {

     msgs.add(
             new AppMessage(
                     "VISA",
                     AppMessage.Direction.RESPONSE,
                     response.rawHex(),
                     vd.decode(
                             response.rawHex()
                     ),
                     response.timestamp(),
                     response.note()
             )
     );
    }


    diag.addAll(
            vt.warnings()
    );
   }

   if (mt != null) {

    // MASTERCARD REQUEST
    for (var request : mt.requests()) {

     msgs.add(
             new AppMessage(
                     "MASTERCARD",
                     AppMessage.Direction.REQUEST,
                     request.rawHex(),
                     md.decode(
                             request.rawHex()
                     ),
                     request.timestamp(),
                     request.note()
             )
     );
    }

    // MASTERCARD RESPONSE
    for (var response : mt.responses()) {

     msgs.add(
             new AppMessage(
                     "MASTERCARD",
                     AppMessage.Direction.RESPONSE,
                     response.rawHex(),
                     md.decode(
                             response.rawHex()
                     ),
                     response.timestamp(),
                     response.note()
             )
     );
    }

    diag.addAll(
            mt.warnings()
    );
   }

   /*
    * =================================================
    * EVIDENCIA VISA
    * =================================================
    */

   if (vt != null) {

    String slice =
            visaEvidence.getOrDefault(
                    id,
                    ""
            );


    evidenceV =
            slice;


    /*
     * Solo utilizar STAN Visa cuando HPDH
     * no proporcionó P11.
     */
    if (stan == null) {

     stan =
             first(
                     STAN,
                     slice
             );
    }


    if (rrn == null) {

     rrn =
             first(
                     RRN,
                     slice
             );
    }


    if (term == null) {

     term =
             first(
                     TERM,
                     slice
             );
    }
   }


   /*
    * El buscador actual requiere STAN/P11.
    */

   if (stan == null) {

    continue;
   }


   /*
    * =================================================
    * APP OPERATION
    * =================================================
    *
    * Cada correlationId permanece independiente.
    */

   ops.add(
           new AppOperation(
                   id,
                   id,
                   stan,
                   rrn,
                   term,
                   msgs,
                   evidenceH,
                   evidenceV,
                   mark1Evidence.getOrDefault(id, ""),
                   diag
           )
   );
  }


  /*
   * =====================================================
   * ÍNDICE P11 / DE11
   * =====================================================
   *
   * Puede haber varias operaciones con el mismo P11.
   *
   * Ejemplo:
   *
   * COMPRA
   * P11 = A
   * CID = C1
   *
   * REVERSO
   * P11 = A
   * CID = C3
   *
   * NO se fusionan.
   */

  Map<String, List<AppOperation>> by =
          new LinkedHashMap<>();


  for (var operation : ops) {

   by
           .computeIfAbsent(
                   operation.de11(),
                   key ->
                           new ArrayList<>()
           )
           .add(
                   operation
           );
  }


  /*
   * =====================================================
   * RELACIONES ENTRE OPERACIONES
   * =====================================================
   *
   * Aquí entra nuestra NUEVA lógica.
   *
   * Ejemplos:
   *
   * C1 COMPRA ORIGINAL
   * │
   * └── C2 ANULACIÓN
   *
   *
   * C1 COMPRA ORIGINAL
   * │
   * └── C3 REVERSO
   *
   *
   * IMPORTANTE:
   *
   * Esto NO modifica:
   *
   * - correlationId;
   * - mensajes HPDH;
   * - mensajes Visa;
   * - búsqueda por P11;
   * - agrupamiento existente.
   *
   * Solamente crea relaciones entre AppOperation
   * ya construidas.
   */

  List<OperationRelation> relations =
          OperationRelationResolver.resolve(
                  ops
          );


  /*
   * =====================================================
   * RESUMEN
   * =====================================================
   */

  int messages =
          ops
                  .stream()
                  .mapToInt(
                          operation ->
                                  operation
                                          .messages()
                                          .size()
                  )
                  .sum();


  String summary =

          "Operaciones identificadas: "
                  + ops.size()

                  + "  ·  Mensajes identificados: "
                  + messages

                  + "  ·  HPDH: "
                  + hmap.size()

                  + "  ·  Visa: "
                  + vmap.size()

                  + " · Mastercard: "
                  + mmap.size();;


  /*
   * =====================================================
   * DATASET FINAL
   * =====================================================
   */

  return new RealDataset(
          ops,
          by,
          relations,
          summary
  );
 }


 /*
  * =========================================================
  * EVIDENCIA VISA
  * =========================================================
  */

 private static Map<String, String> readVisaEvidenceAll(
         Path file,
         Set<String> ids,
         AtomicBoolean cancel
 ) throws IOException {

  Map<String, StringBuilder> builders =
          new HashMap<>();


  for (String id : ids) {

   builders.put(
           id,
           new StringBuilder()
   );
  }


  Pattern cid =
          Pattern.compile(
                  "[0-9a-fA-F]{8}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{12}"
          );


  try (
          var reader =
                  Files.newBufferedReader(
                          file,
                          StandardCharsets.UTF_8
                  )
  ) {

   String line;


   while (
           (line = reader.readLine())
                   != null
   ) {

    if (cancel.get()) {

     return Map.of();
    }


    Matcher matcher =
            cid.matcher(
                    line
            );


    Set<String> seen =
            new HashSet<>();


    while (matcher.find()) {

     String id =
             matcher.group();


     StringBuilder builder =
             builders.get(
                     id
             );


     if (
             builder != null
                     &&
                     seen.add(id)
     ) {

      builder
              .append(
                      line
              )
              .append(
                      System.lineSeparator()
              );
     }
    }
   }
  }


  Map<String, String> out =
          new HashMap<>();


  builders.forEach(
          (key, value) ->
                  out.put(
                          key,
                          value.toString()
                  )
  );


  return out;
 }

 private static Map<String, String> readMastercardEvidenceAll(
         Path file,
         Set<String> ids,
         AtomicBoolean cancel
 ) throws IOException {

  Map<String, StringBuilder> builders =
          new HashMap<>();

  for (String id : ids) {
   builders.put(
           id,
           new StringBuilder()
   );
  }

  Pattern cid =
          Pattern.compile(
                  "[0-9a-fA-F]{8}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{12}"
          );

  String currentId =
          null;

  try (
          var reader =
                  Files.newBufferedReader(
                          file,
                          StandardCharsets.UTF_8
                  )
  ) {

   String line;

   while ((line = reader.readLine()) != null) {

    if (cancel.get()) {
     return Map.of();
    }

    Matcher matcher =
            cid.matcher(line);

    String lineId =
            null;

    while (matcher.find()) {

     String candidate =
             matcher.group();

     if (builders.containsKey(candidate)) {
      lineId = candidate;
      break;
     }
    }

    if (lineId != null) {
     currentId = lineId;
    }

    if (currentId != null) {

     StringBuilder builder =
             builders.get(currentId);

     if (builder != null) {
      builder
              .append(line)
              .append(
                      System.lineSeparator()
              );
     }
    }
   }
  }

  Map<String, String> out =
          new HashMap<>();

  builders.forEach(
          (key, value) ->
                  out.put(
                          key,
                          value.toString()
                  )
  );

  return out;
 }

 private static Map<String, String> readMark1Evidence(
         Path file,
         Set<String> ids,
         AtomicBoolean cancel
 ) throws IOException {
  Map<String, StringBuilder> builders =
          new LinkedHashMap<>();
  Map<String, String> normalizedIds =
          new HashMap<>();

  for (String id : ids) {
   builders.put(id, new StringBuilder());
   normalizedIds.put(id.toLowerCase(Locale.ROOT), id);
  }

  Pattern correlationId =
          Pattern.compile(
                  "[0-9a-fA-F]{8}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{4}-"
                          + "[0-9a-fA-F]{12}"
          );

  try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
   String line;
   while ((line = reader.readLine()) != null) {
    if (cancel.get()) {
     return Map.of();
    }

    Matcher matcher = correlationId.matcher(line);
    Set<String> lineIds = new HashSet<>();
    while (matcher.find()) {
     String id = normalizedIds.get(
             matcher.group().toLowerCase(Locale.ROOT)
     );
     if (id != null && lineIds.add(id)) {
      builders.get(id)
              .append(line)
              .append(System.lineSeparator());
     }
    }
   }
  }

  Map<String, String> out = new LinkedHashMap<>();
  builders.forEach((id, text) -> out.put(id, text.toString()));
  return out;
 }

 /*
  * =========================================================
  * PRIMER MATCH
  * =========================================================
  */

 private static String first(
         Pattern pattern,
         String value
 ) {

  Matcher matcher =
          pattern.matcher(
                  value
          );


  return matcher.find()
          ? matcher.group(1)
          : null;
 }
}