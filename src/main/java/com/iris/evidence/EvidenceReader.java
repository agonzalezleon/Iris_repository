package com.iris.evidence;

import java.io.*;import java.nio.charset.StandardCharsets;

/** Carga bajo demanda exactamente el rango de bytes de la evidencia. */
public final class EvidenceReader {
    public String read(TransactionEvidence evidence) throws IOException {
        SourceRange r=evidence.source(); long len=r.endOffset()-r.startOffset();
        if(len>20_000_000) throw new IOException("Fragmento de evidencia demasiado grande: "+len+" bytes");
        byte[] bytes=new byte[(int)len];
        try(RandomAccessFile f=new RandomAccessFile(r.file().toFile(),"r")){f.seek(r.startOffset());f.readFully(bytes);}
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
