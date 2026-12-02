package com.warehouse.io.serialization;

import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.IOException;
import java.nio.file.Path;

public interface Serializer {

    /** Короткое имя формата. Совпадает с расширением файла: json, bin. */
    String format();

    /** Сохранение в актуальную версию. */
    default void save(HashTable<Integer, Batch> table, Path file) throws IOException {
        save(table, file, Batch.CURRENT_VERSION);
    }

    /** Сохранение в указанную (в том числе старую) версию схемы: обратная совместимость. */
    void save(HashTable<Integer, Batch> table, Path file, int targetVersion) throws IOException;

    /** Загрузка + версия, в которой лежал файл. Записи уже приведены к актуальной версии (мигрированы). */
    LoadedTable loadWithVersion(Path file) throws IOException;

    /** Загрузка без версии (для тестов и случаев, когда версия не нужна). */
    default HashTable<Integer, Batch> load(Path file) throws IOException {
        return loadWithVersion(file).table();
    }
}
