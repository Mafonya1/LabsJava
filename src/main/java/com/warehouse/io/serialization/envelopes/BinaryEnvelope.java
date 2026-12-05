package com.warehouse.io.serialization.envelopes;

import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.Serial;
import java.io.Serializable;

//Обертка для BIN-файла: явная версия схемы + данные.
public class BinaryEnvelope implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    public static final int CURRENT_VERSION = 1;

    private final int schema_version;
    private final HashTable<Integer, Batch> table;

    public BinaryEnvelope(int schemaVersion, HashTable<Integer, Batch> table) {
        this.schema_version = schemaVersion;
        this.table = table;
    }

    public int getSchemaVersion() { return schema_version; }
    public HashTable<Integer, Batch> getTable() { return table; }
}