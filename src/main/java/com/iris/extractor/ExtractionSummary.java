package com.iris.extractor;

public record ExtractionSummary(long linesRead, int transactions, int unassignedLines, int ambiguousAssociations) {}
