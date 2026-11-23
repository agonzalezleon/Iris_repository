package com.iris.evidence;

/** Evidencia Nivel 1: referencia al bloque contiguo original; no duplica el archivo en memoria. */
public record TransactionEvidence(String protocol, String correlationId, SourceRange source, boolean complete) {}
