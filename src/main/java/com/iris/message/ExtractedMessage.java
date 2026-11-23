package com.iris.message;
import com.iris.evidence.SourceRange;
public record ExtractedMessage(String id,String correlationId,String protocol,Direction direction,String rawHex,SourceRange source,Association association,String note){
 public enum Direction{REQUEST,RESPONSE}
 public enum Association{DIRECT,RRN_MATCH,AMBIGUOUS,NOT_FOUND}
}
