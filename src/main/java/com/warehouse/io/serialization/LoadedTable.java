package com.warehouse.io.serialization;

import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

/** Результат загрузки: таблица (уже в актуальной версии) и версия, в которой был файл. */
public record LoadedTable(HashTable<Integer, Batch> table, int sourceVersion) {

    public boolean isOldVersion() {
        return sourceVersion < Batch.CURRENT_VERSION;
    }
}
