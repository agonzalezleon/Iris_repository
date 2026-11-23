package com.iris.hpdh;
import com.iris.hpdh.HpdhExtractionModel.Transaction;
import java.util.List;
public record HpdhDiagnostics(int transactions,int requests,int responses,int missingRequests,int missingResponses,int repeatedRequests,int repeatedResponses){
 public static HpdhDiagnostics of(List<Transaction> tx){int rq=0,rs=0,mrq=0,mrs=0,rrq=0,rrs=0;for(var t:tx){rq+=t.requests().size();rs+=t.responses().size();if(t.requests().isEmpty())mrq++;if(t.responses().isEmpty())mrs++;if(t.requests().size()>1)rrq++;if(t.responses().size()>1)rrs++;}return new HpdhDiagnostics(tx.size(),rq,rs,mrq,mrs,rrq,rrs);}
 @Override public String toString(){return "HPDH transactions="+transactions+", requests="+requests+", responses="+responses+", sinRequest="+missingRequests+", sinResponse="+missingResponses+", requestRepetido="+repeatedRequests+", responseRepetido="+repeatedResponses;}
}
