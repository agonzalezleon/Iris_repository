package com.iris.message;

import com.iris.evidence.SourceRange;
import com.iris.model.LogTimestamp;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Nivel 2 Visa.
 *
 * REQUEST:
 *   Trace Output --> con correlationId.
 *
 * RESPONSE:
 *   Trace Input <--.
 *
 * Prioridad para asociar Response:
 *
 *   1. rawTrace exacto publicado por el flujo -> correlationId.
 *   2. correlationId directa en Trace Input, si existiera.
 *   3. Financial response + RRN único.
 *   4. Reject trace detected con RAW exacto + socket correlationId/RRN.
 *
 * REJECT:
 *
 *   Un Trace Input cuyo RAW empieza por 1A
 *   es una RESPONSE VISA válida.
 *
 *   "Reject trace detected" ayuda a confirmar/clasificar
 *   el Reject, pero NO sustituye el RAW del Trace Input.
 */
public final class VisaMessageExtractor {


 /*
  * =========================================================
  * PATRONES
  * =========================================================
  */

 private static final Pattern CID =
         Pattern.compile(
                 "\\[([0-9a-fA-F-]{36})]"
         );


 private static final Pattern RRN =
         Pattern.compile(
                 "(?:rrn|networkRrn|retrievalReferenceNumber)"
                         + "[^0-9]{0,20}([0-9]{12})",
                 Pattern.CASE_INSENSITIVE
         );


 /*
  * Trace Output -->
  *
  * Hex:[00 00 16 ...]
  */
 private static final Pattern HEX_OUT =
         Pattern.compile(
                 "Hex:\\[([^]]+)]"
         );


 /*
  * Trace Input <--
  *
  * | Hex 1A 81 01 ... | Bytes: 347
  */
 private static final Pattern HEX_IN =
         Pattern.compile(
                 "\\| Hex ([0-9A-Fa-f ]+?) \\| Bytes:"
         );


 private static final Pattern STAN_JSON =
         Pattern.compile(
                 "\\\"systemsTraceAuditNumber\\\"\\s*:\\s*"
                         + "\\\"([0-9]+)\\\""
         );


 /*
  * rawTrace publicado posteriormente por el flujo.
  *
  * "rawTrace":"1A810101..."
  */
 private static final Pattern RAW_TRACE =
         Pattern.compile(
                 "\\\"rawTrace\\\"\\s*:\\s*"
                         + "\\\"([0-9A-Fa-f ]+)\\\""
         );


 /*
  * Response with socket correlationId=...
  */
 private static final Pattern SOCKET_CORRELATION =
         Pattern.compile(
                 "Response with socket correlationId="
                         + "([0-9a-fA-F-]{36})",
                 Pattern.CASE_INSENSITIVE
         );


 /*
  * rejectCode publicado por el adapter.
  */
 private static final Pattern REJECT_CODE =
         Pattern.compile(
                 "\\\"rejectCode\\\"\\s*:\\s*"
                         + "(?:\\\"([^\\\"]+)\\\"|null)",
                 Pattern.CASE_INSENSITIVE
         );


 /*
  * Reject trace detected:
  * 1A810101...
  */
 private static final Pattern REJECT_TRACE =
         Pattern.compile(
                 "Reject trace detected:\\s*([0-9A-Fa-f]+)",
                 Pattern.CASE_INSENSITIVE
         );


 /*
  * =========================================================
  * API
  * =========================================================
  */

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


  /*
   * RRN conocido por correlationId.
   */
  Map<String, String> rrnByCid =
          new LinkedHashMap<>();


  /*
   * Requests encontrados.
   */
  Map<String, List<ExtractedMessage>> requests =
          new LinkedHashMap<>();


  /*
   * Responses encontrados.
   *
   * Aquí entran tanto:
   *
   * FINANCIAL RESPONSE
   * REJECT
   */
  Map<String, List<ExtractedMessage>> responses =
          new LinkedHashMap<>();


  Map<String, List<String>> warnings =
          new LinkedHashMap<>();


  /*
   * =====================================================
   * ÍNDICES FUERTES
   * =====================================================
   */


  /*
   * RAW exacto -> correlationId.
   *
   * Este será nuestro vínculo principal para
   * los Trace Input que llegan con [].
   */
  Map<String, String> cidByRawTrace =
          new HashMap<>();


  /*
   * RAW -> RRN.
   */
  Map<String, String> rrnByRawTrace =
          new HashMap<>();


  /*
   * RAW -> rejectCode.
   */
  Map<String, String> rejectCodeByRawTrace =
          new HashMap<>();


  /*
   * RRN -> correlationIds.
   *
   * Es auxiliar.
   *
   * Solo lo utilizaremos si para ese RRN existe
   * una única correlationId posible.
   */
  Map<String, LinkedHashSet<String>> cidsByRrn =
          new HashMap<>();


  /*
   * =====================================================
   * PASADA 1
   *
   * REQUESTS + ÍNDICES TRANSACCIONALES
   * =====================================================
   */

  for (Line line : lines) {


   if (cancelled.get()) {
    return Map.of();
   }


   String text =
           line.text;


   String directCid =
           cid(text);


   /*
    * Si cualquier evento con correlationId
    * contiene un RRN, lo registramos como control.
    */
   if (directCid != null) {


    String rrn =
            value(
                    RRN,
                    text
            );


    if (rrn != null) {


     rrnByCid.put(
             directCid,
             rrn
     );


     addCidByRrn(
             cidsByRrn,
             rrn,
             directCid
     );
    }
   }


   /*
    * =================================================
    * REQUEST VISA
    * =================================================
    */

   if (
           directCid != null
                   &&
                   text.contains(
                           "Trace Output -->"
                   )
   ) {


    String hex =
            value(
                    HEX_OUT,
                    text
            );


    if (hex != null) {


     add(
             requests,
             directCid,
             msg(
                     file,
                     directCid,
                     ExtractedMessage.Direction.REQUEST,
                     hex,
                     line,
                     ExtractedMessage.Association.DIRECT,
                     "Trace Output con correlationId"
             )
     );
    }
   }


   /*
    * =================================================
    * SOCKET RESPONSE
    * =================================================
    *
    * Ejemplo:
    *
    * Response with socket correlationId=...
    *
    * Esta línea contiene:
    *
    * - correlationId
    * - RRN
    * - STAN
    * - rejectCode cuando corresponde
    */

   Matcher socketMatcher =
           SOCKET_CORRELATION.matcher(
                   text
           );


   if (socketMatcher.find()) {


    String socketCid =
            socketMatcher.group(1);


    String rrn =
            value(
                    RRN,
                    text
            );


    if (rrn != null) {


     rrnByCid.put(
             socketCid,
             rrn
     );


     addCidByRrn(
             cidsByRrn,
             rrn,
             socketCid
     );
    }
   }


   /*
    * =================================================
    * RAW TRACE PUBLICADO
    * =================================================
    *
    * Este es el vínculo más importante.
    *
    * Ejemplo real:
    *
    * Response with Kafka, Mark1 model
    * correlationId=fbe...
    *
    * "trace":{
    *      "rawTrace":"1A810101..."
    * }
    *
    * Por tanto:
    *
    * RAW EXACTO
    *      ↓
    * correlationId
    */

   String rawTrace =
           value(
                   RAW_TRACE,
                   text
           );


   if (rawTrace != null) {


    String normalizedRaw =
            compactHex(
                    rawTrace
            );


    String flowCid =
            directCid;


    /*
     * Puede venir:
     *
     * correlationId=...
     *
     * dentro del texto.
     */
    if (flowCid == null) {


     flowCid =
             correlationFromText(
                     text
             );
    }


    if (flowCid != null) {


     cidByRawTrace.put(
             normalizedRaw,
             flowCid
     );


     /*
      * RRN asociado al mismo RAW.
      */
     String rrn =
             value(
                     RRN,
                     text
             );


     if (rrn != null) {


      rrnByRawTrace.put(
              normalizedRaw,
              rrn
      );


      rrnByCid.put(
              flowCid,
              rrn
      );


      addCidByRrn(
              cidsByRrn,
              rrn,
              flowCid
      );
     }


     /*
      * Reject code del mismo flujo.
      */
     String rejectCode =
             value(
                     REJECT_CODE,
                     text
             );


     if (rejectCode != null) {


      rejectCodeByRawTrace.put(
              normalizedRaw,
              rejectCode
      );
     }
    }
   }
  }


  /*
   * =====================================================
   * PASADA 2
   *
   * TRACE INPUT
   * =====================================================
   */

  for (
          int i = 0;
          i < lines.size();
          i++
  ) {


   if (cancelled.get()) {
    return Map.of();
   }


   Line traceInput =
           lines.get(i);


   /*
    * Solamente queremos el RAW físico
    * recibido desde Visa.
    */
   if (
           !traceInput.text.contains(
                   "Trace Input <--"
           )
   ) {


    continue;
   }


   String hex =
           value(
                   HEX_IN,
                   traceInput.text
           );


   if (hex == null) {
    continue;
   }


   String normalizedRaw =
           compactHex(
                   hex
           );


   /*
    * =================================================
    * CLASIFICACIÓN
    * =================================================
    */


   /*
    * Regla confirmada:
    *
    * 1A = REJECT.
    */
   boolean reject =
           normalizedRaw.startsWith(
                   "1A"
           );


   String responseType =
           reject
                   ? "REJECT"
                   : "FINANCIAL_RESPONSE";


   /*
    * =================================================
    * ASOCIACIÓN PRIORIDAD 1
    *
    * RAW EXACTO -> CID
    * =================================================
    */

   String flowCid =
           cidByRawTrace.get(
                   normalizedRaw
           );


   String associationNote =
           null;


   if (flowCid != null) {


    associationNote =
            "Trace Input asociado por rawTrace exacto"
                    +
                    (
                            reject
                                    ? " · REJECT"
                                    : " · FINANCIAL RESPONSE"
                    );
   }


   /*
    * =================================================
    * ASOCIACIÓN PRIORIDAD 2
    *
    * CID directa en Trace Input
    * =================================================
    */

   if (flowCid == null) {


    String directCid =
            cid(
                    traceInput.text
            );


    if (directCid != null) {


     flowCid =
             directCid;


     associationNote =
             "Trace Input con correlationId directa"
                     +
                     (
                             reject
                                     ? " · REJECT"
                                     : " · FINANCIAL RESPONSE"
                     );
    }
   }


   /*
    * =================================================
    * ASOCIACIÓN PRIORIDAD 3
    *
    * RUTAS AUXILIARES
    * =================================================
    */

   if (flowCid == null) {


    Resolution resolution;


    if (reject) {


     resolution =
             resolveReject(
                     lines,
                     i,
                     normalizedRaw,
                     cidsByRrn
             );

    } else {


     resolution =
             resolveFinancial(
                     lines,
                     i,
                     cidsByRrn
             );
    }


    if (resolution != null) {


     flowCid =
             resolution.cid;


     associationNote =
             resolution.note;
    }
   }


   /*
    * =================================================
    * RESPONSE RESUELTA
    * =================================================
    */

   if (flowCid != null) {


    String note =
            associationNote == null
                    ? "Trace Input Visa"
                    : associationNote;


    /*
     * Si además conseguimos rejectCode
     * desde la respuesta publicada,
     * lo dejamos como trazabilidad.
     */
    String rejectCode =
            rejectCodeByRawTrace.get(
                    normalizedRaw
            );


    if (
            reject
                    &&
                    rejectCode != null
    ) {


     note +=
             " · rejectCode="
                     + rejectCode;
    }


    add(
            responses,
            flowCid,
            msg(
                    file,
                    flowCid,
                    ExtractedMessage.Direction.RESPONSE,
                    hex,
                    traceInput,
                    ExtractedMessage.Association.DIRECT,
                    note
            )
    );

   } else {


    /*
     * Tenemos una Response real físicamente,
     * pero no pudimos demostrar a qué
     * transacción pertenece.
     *
     * NO tomamos una operación cercana.
     */

    warnings
            .computeIfAbsent(
                    "__UNRESOLVED__",
                    key ->
                            new ArrayList<>()
            )
            .add(
                    "Visa Response "
                            + responseType
                            + " encontrada en línea "
                            + traceInput.lineNo
                            + " pero sin correlationId segura"
            );
   }
  }


  /*
   * =====================================================
   * RESULTADO
   * =====================================================
   */


  LinkedHashSet<String> ids =
          new LinkedHashSet<>();


  ids.addAll(
          rrnByCid.keySet()
  );


  ids.addAll(
          requests.keySet()
  );


  /*
   * IMPORTANTE:
   *
   * También debemos incorporar correlationIds
   * conocidas únicamente por Response.
   */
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


 /*
  * =========================================================
  * RESPONSE FINANCIAL
  * =========================================================
  */

 private static Resolution resolveFinancial(
         List<Line> lines,
         int traceIndex,
         Map<String, LinkedHashSet<String>> cidsByRrn
 ) {


  int end =
          Math.min(
                  lines.size(),
                  traceIndex + 12
          );


  for (
          int i = traceIndex + 1;
          i < end;
          i++
  ) {


   String text =
           lines.get(i).text;


   /*
    * No atravesar otra trama física.
    */
   if (
           text.contains(
                   "Trace Input <--"
           )
                   ||
                   text.contains(
                           "Trace Output -->"
                   )
   ) {


    break;
   }


   if (
           text.contains(
                   "Financial Visa response unpacked"
           )
   ) {


    String rrn =
            value(
                    RRN,
                    text
            );


    String uniqueCid =
            uniqueCidForRrn(
                    cidsByRrn,
                    rrn
            );


    if (uniqueCid != null) {


     return new Resolution(
             uniqueCid,
             "Trace Input "
                     + "+ Financial Visa response unpacked "
                     + "+ RRN"
     );
    }
   }
  }


  return null;
 }


 /*
  * =========================================================
  * REJECT
  * =========================================================
  *
  * IMPORTANTE:
  *
  * El log está intercalado.
  *
  * Por eso NO usamos:
  *
  * "el Reject más cercano".
  *
  * Primero verificamos que:
  *
  * Reject trace detected
  *
  * contenga EXACTAMENTE el mismo RAW del Trace Input.
  */

 private static Resolution resolveReject(
         List<Line> lines,
         int traceIndex,
         String normalizedRaw,
         Map<String, LinkedHashSet<String>> cidsByRrn
 ) {


  boolean sameRejectConfirmed =
          false;


  /*
   * Ventana más amplia porque los threads
   * están intercalados.
   *
   * La seguridad no depende de cercanía,
   * depende de igualdad del RAW.
   */
  int end =
          Math.min(
                  lines.size(),
                  traceIndex + 80
          );


  for (
          int i = traceIndex + 1;
          i < end;
          i++
  ) {


   String text =
           lines.get(i).text;


   /*
    * =================================================
    * CONFIRMAR EL MISMO REJECT
    * =================================================
    */

   Matcher rejectMatcher =
           REJECT_TRACE.matcher(
                   text
           );


   if (rejectMatcher.find()) {


    String detectedRaw =
            compactHex(
                    rejectMatcher.group(1)
            );


    if (
            detectedRaw.equals(
                    normalizedRaw
            )
    ) {


     sameRejectConfirmed =
             true;


     continue;
    }
   }


   /*
    * =================================================
    * DESPUÉS DE CONFIRMAR EL RAW
    * =================================================
    */

   if (sameRejectConfirmed) {


    /*
     * Response with socket correlationId=...
     */
    Matcher socketMatcher =
            SOCKET_CORRELATION.matcher(
                    text
            );


    if (socketMatcher.find()) {


     String cid =
             socketMatcher.group(1);


     return new Resolution(
             cid,
             "Trace Input REJECT "
                     + "+ Reject trace detected RAW exacto "
                     + "+ socket correlationId"
     );
    }


    /*
     * O RRN único.
     */
    String rrn =
            value(
                    RRN,
                    text
            );


    if (rrn != null) {


     String uniqueCid =
             uniqueCidForRrn(
                     cidsByRrn,
                     rrn
             );


     if (uniqueCid != null) {


      return new Resolution(
              uniqueCid,
              "Trace Input REJECT "
                      + "+ Reject trace detected RAW exacto "
                      + "+ RRN"
      );
     }
    }
   }
  }


  return null;
 }


 /*
  * =========================================================
  * MENSAJE EXTRAÍDO
  * =========================================================
  */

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

          "VISA",

          direction,

          /*
           * Conservar RAW completo.
           *
           * En Reject:
           *
           * 1A 81 01 ...
           */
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


 /*
  * =========================================================
  * AGREGAR
  * =========================================================
  */

 private static void add(
         Map<String, List<ExtractedMessage>> map,
         String key,
         ExtractedMessage value
 ) {


  map
          .computeIfAbsent(
                  key,
                  ignored ->
                          new ArrayList<>()
          )
          .add(
                  value
          );
 }


 /*
  * =========================================================
  * RRN → CID
  * =========================================================
  */

 private static void addCidByRrn(
         Map<String, LinkedHashSet<String>> map,
         String rrn,
         String cid
 ) {


  if (
          rrn == null
                  ||
                  cid == null
  ) {


   return;
  }


  map
          .computeIfAbsent(
                  rrn,
                  ignored ->
                          new LinkedHashSet<>()
          )
          .add(
                  cid
          );
 }


 /*
  * Solo devuelve correlationId si el RRN
  * identifica UNA única transacción en el índice.
  */

 private static String uniqueCidForRrn(
         Map<String, LinkedHashSet<String>> cidsByRrn,
         String rrn
 ) {


  if (rrn == null) {
   return null;
  }


  Set<String> cids =
          cidsByRrn.get(
                  rrn
          );


  if (
          cids == null
                  ||
                  cids.size() != 1
  ) {


   return null;
  }


  return cids
          .iterator()
          .next();
 }


 /*
  * =========================================================
  * CID []
  * =========================================================
  */

 private static String cid(
         String text
 ) {


  Matcher matcher =
          CID.matcher(
                  text
          );


  return matcher.find()
          ? matcher.group(1)
          : null;
 }


 /*
  * =========================================================
  * correlationId=...
  * =========================================================
  */

 private static String correlationFromText(
         String text
 ) {


  Matcher socketMatcher =
          SOCKET_CORRELATION.matcher(
                  text
          );


  if (socketMatcher.find()) {


   return socketMatcher.group(1);
  }


  Pattern generic =
          Pattern.compile(
                  "correlationId[=\\\"]+"
                          + "([0-9a-fA-F-]{36})",
                  Pattern.CASE_INSENSITIVE
          );


  Matcher matcher =
          generic.matcher(
                  text
          );


  return matcher.find()
          ? matcher.group(1)
          : null;
 }


 /*
  * =========================================================
  * EXTRAER VALOR REGEX
  * =========================================================
  */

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


 /*
  * =========================================================
  * NORMALIZAR HEX
  * =========================================================
  *
  * Solo para comparar.
  *
  * NO modifica el RAW que guardamos.
  */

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


 /*
  * =========================================================
  * LECTURA DEL LOG
  * =========================================================
  */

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


 /*
  * =========================================================
  * MODELOS INTERNOS
  * =========================================================
  */

 private record Resolution(
         String cid,
         String note
 ) {}


 private record Line(
         long lineNo,
         long start,
         long end,
         String text
 ) {}
}