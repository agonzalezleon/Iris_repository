package com.iris.evidence;

import java.nio.file.Path;

public record SourceRange(Path file, long startOffset, long endOffset, long startLine, long endLine) {
    public SourceRange {
        if (startOffset < 0 || endOffset < startOffset) throw new IllegalArgumentException("Rango de offsets inválido");
        if (startLine < 1 || endLine < startLine) throw new IllegalArgumentException("Rango de líneas inválido");
    }
}
