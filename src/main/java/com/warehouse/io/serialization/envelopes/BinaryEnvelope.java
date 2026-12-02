package com.warehouse.io.serialization.envelopes;

import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.Serial;
import java.io.Serializable;

/** Обёртка для BIN-файла: явная версия схемы + данные. */
public class BinaryEnvelope implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int schemaVersion;
    private final HashTable<Integer, Batch> table;

    public BinaryEnvelope(int schemaVersion, HashTable<Integer, Batch> table) {
        this.schemaVersion = schemaVersion;
        this.table = table;
    }

    public int getSchemaVersion() { return schemaVersion; }
    public HashTable<Integer, Batch> getTable() { return table; }
}
