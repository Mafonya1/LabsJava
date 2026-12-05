package com.warehouse.io.serialization.envelopes;

import com.warehouse.model.Batch;
import java.util.List;

// Обертка для JSON-файла: версия схемы + данные.

public record JsonEnvelope(int schema_version, List<Batch> items) {
    public static final int CURRENT_VERSION = 1;
}