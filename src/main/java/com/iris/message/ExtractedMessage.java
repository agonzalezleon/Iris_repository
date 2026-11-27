package com.iris.message;
import com.iris.evidence.SourceRange;
import java.time.OffsetDateTime;
public record ExtractedMessage(String id,String correlationId,String protocol,Direction direction,String rawHex,SourceRange source,Association association,OffsetDateTime timestamp,String note){
 public enum Direction{REQUEST,RESPONSE}
 public enum Association{DIRECT,RRN_MATCH,AMBIGUOUS,NOT_FOUND}
}
