package com.iris.extractor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

public interface TransactionLogExtractor {
    ExtractionResult extract(Path file, AtomicBoolean cancelled) throws IOException;
}
