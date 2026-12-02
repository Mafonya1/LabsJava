package com.warehouse.io;

import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.ImportedBatch;
import com.warehouse.structure.HashTable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class CsvSaver {

    // 1. Сохранение из HashTable в актуальную версию
    public void save(HashTable<Integer, Batch> table, Path file) throws IOException {
        save(table, file, Batch.CURRENT_VERSION);
    }

    // 2. Сохранение из HashTable с выбором версии (v1, v2 или v3)
    public void save(HashTable<Integer, Batch> table, Path file, int targetVersion) throws IOException {
        List<Batch> batches;
        synchronized (table) {
            batches = table.values();
        }
        save(batches, file, targetVersion);
    }

    // 3. Ваш исходный метод для List (сохраняет в актуальную версию)
    public void save(List<Batch> batches, Path file) throws IOException {
        save(batches, file, Batch.CURRENT_VERSION);
    }

    // 4. Основной метод записи с поддержкой обратной совместимости (v1 / v2 / v3)
    public void save(List<Batch> batches, Path file, int targetVersion) throws IOException {
        if (targetVersion < 1 || targetVersion > Batch.CURRENT_VERSION) {
            throw new IllegalArgumentException("Неподдерживаемая версия CSV: " + targetVersion);
        }

        try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            // Выбираем заголовок в зависимости от версии
            w.write(CsvFormat.headerFor(targetVersion));
            w.newLine();

            for (Batch b : batches) {
                w.write(toLine(b, targetVersion));
                w.newLine();
            }
        }
    }


    private String toLine(Batch b, int targetVersion) {
        String type;
        String country = "";
        String customsCode = "";

        if (b instanceof ImportedBatch ib) {
            type = CsvFormat.TYPE_IMPORTED;
            country = ib.getCountry();
            customsCode = ib.getCustomsCode();
        } else if (b instanceof ArchivedBatch) {
            type = CsvFormat.TYPE_ARCHIVED;
        } else {
            throw new IllegalArgumentException("Неизвестный тип: " + b.getClass());
        }
        String delimiter = String.valueOf(CsvFormat.DELIMITER);

        // v1: 8 колонок, v2: + changeDate, v3: + note. Поля новее targetVersion не пишутся (осознанная потеря).
        List<String> cols = new ArrayList<>(List.of(
                type,
                String.valueOf(b.getArticle()),
                CsvFormat.escape(b.getName()),
                String.valueOf(b.getQuantity()),
                String.valueOf(b.getCell()),
                CsvFormat.escape(b.getArrivalDate()),
                CsvFormat.escape(country),
                CsvFormat.escape(customsCode)));
        if (targetVersion >= 2) cols.add(CsvFormat.escape(b.getChangeDate()));
        if (targetVersion >= 3) cols.add(CsvFormat.escape(b.getNote()));
        return String.join(delimiter, cols);
    }
}