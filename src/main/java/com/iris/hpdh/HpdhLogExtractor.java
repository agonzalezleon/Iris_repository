package com.iris.hpdh;

import com.iris.hpdh.HpdhExtractionModel.*;
import com.iris.model.LogTimestamp;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;

/**
 * Extractor HPDH diseñado para logs concurrentes.
 * correlationId es la clave principal. STAN/messageId/terminal/RRN son controles y nunca reemplazan
 * silenciosamente a correlationId.
 */
public final class HpdhLogExtractor {
    private static final Pattern BRACKET_CID = Pattern.compile("\\[([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})]");
    private static final Pattern JSON_CID = Pattern.compile("\\\"correlationId\\\"\\s*:\\s*\\\"([0-9a-fA-F-]{36})\\\"");
    private static final Pattern MESSAGE_ID = Pattern.compile("\\\"messageId\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
    private static final Pattern STAN = Pattern.compile("\\\"systemsTraceAuditNumber\\\"\\s*:\\s*\\\"([0-9]+)\\\"");
    private static final Pattern HPDH_D011 =
            Pattern.compile(
                    "\\bD011:\\s*([0-9]+)\\b"
            );
    private static final Pattern TERMINAL = Pattern.compile("\\\"terminalIdentification\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
    private static final Pattern RRN = Pattern.compile("\\\"retrievalReferenceNumber\\\"\\s*:\\s*\\\"([0-9]+)\\\"");
    private static final Pattern INPUT_TRACE = Pattern.compile("(?:input\\.trace|processing\\.hpdh\\.inbound\\.trace)[^0-9A-Fa-f]*([0-9A-Fa-f][0-9A-Fa-f](?:[0-9A-Fa-f\\s]*))", Pattern.CASE_INSENSITIVE);
    private static final Pattern RAW_HEX = Pattern.compile("(?:trace|RAW|rawTrace)\\s*[:=]\\s*\\[?([0-9A-Fa-f][0-9A-Fa-f](?:[0-9A-Fa-f\\s]*))", Pattern.CASE_INSENSITIVE);
    private static final Pattern OUTBOUND = Pattern.compile("(?:outbound wire[^:]*:|outbound wire[^=]*=)\\s*\\[?([0-9A-Fa-f][0-9A-Fa-f](?:[0-9A-Fa-f\\s]*))", Pattern.CASE_INSENSITIVE);

    public List<Transaction> extract(Path file, AtomicBoolean cancelled) throws IOException {
        Map<String, Tx> tx = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file.toFile()), StandardCharsets.UTF_8), 256 * 1024)) {
            String line; long lineNo = 0;
            while ((line = reader.readLine()) != null) {
                if (cancelled.get()) return List.of();
                lineNo++;
                String cid = first(BRACKET_CID,line); if (cid == null) cid = first(JSON_CID,line);
                if (cid == null) continue;
                Tx t = tx.computeIfAbsent(cid, Tx::new);
                LogEvent ev = new LogEvent(lineNo,cid,first(MESSAGE_ID,line),stan(line)
                        ,first(TERMINAL,line),first(RRN,line),line);
                t.events.add(ev);
                String request = requestHex(line);
                if (request != null) t.requests.add(new WireMessage(Direction.REQUEST,cid,normalizeHex(request),lineNo,Confidence.DIRECT_CORRELATION_ID,LogTimestamp.first(line),requestPattern(line)));
                String response = first(OUTBOUND,line);
                if (response != null) t.responses.add(new WireMessage(Direction.RESPONSE,cid,normalizeHex(response),lineNo,Confidence.DIRECT_CORRELATION_ID,LogTimestamp.first(line),"PosProtocolChannelWriter/outbound wire"));
            }
        }
        List<Transaction> out = new ArrayList<>();
        for (Tx t : tx.values()) {
            if (t.requests.isEmpty()) t.diag.add("HPDH Request no encontrado por patrones RAW confirmados.");
            if (t.responses.isEmpty()) t.diag.add("HPDH Response no encontrado por PosProtocolChannelWriter/outbound wire.");
            out.add(new Transaction(t.id,t.events,t.requests,t.responses,t.diag));
        }
        return List.copyOf(out);
    }

    private static String requestHex(String line) {
        if (containsAny(line,"PosProtocolRawInboundTraceHandler","Netty inbound RAW","processing.hpdh.inbound.trace","input.trace")) {
            String v=first(INPUT_TRACE,line); if(v!=null)return v;
            return first(RAW_HEX,line);
        }
        return null;
    }
    private static String requestPattern(String line){
        if(line.contains("PosProtocolRawInboundTraceHandler")) return "PosProtocolRawInboundTraceHandler";
        if(line.contains("Netty inbound RAW")) return "Netty inbound RAW";
        if(line.contains("processing.hpdh.inbound.trace")) return "processing.hpdh.inbound.trace";
        return "input.trace";
    }

    private static String stan(String line) {
        String value = first(STAN, line);

        if (value != null) {
            return value;
        }

        return first(HPDH_D011, line);
    }

    private static boolean containsAny(String s,String... p){for(String x:p)if(s.contains(x))return true;return false;}
    private static String first(Pattern p,String s){Matcher m=p.matcher(s);return m.find()?m.group(1):null;}
    private static String normalizeHex(String s){return s.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.ROOT);}
    private static final class Tx { final String id; final List<LogEvent> events=new ArrayList<>();final List<WireMessage> requests=new ArrayList<>(),responses=new ArrayList<>();final List<String> diag=new ArrayList<>();Tx(String id){this.id=id;} }
}
