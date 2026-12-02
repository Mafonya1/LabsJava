package com.warehouse.io;

import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.ImportedBatch;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class CsvLoader {

    public LoadResult load(Path file) {
        List<Batch> loaded = new ArrayList<>();
        List<LoadError> errors = new ArrayList<>();

        if (!Files.exists(file)) {
            errors.add(new LoadError(-1, "", LoadError.ErrorCode.UNKNOWN_TYPE,
                    "Файл не найден: " + file));
            return new LoadResult(loaded, errors);
        }

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int lineNo = 0;
            int version = Batch.CURRENT_VERSION;      // версию файла определяем по заголовку
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;
                if (lineNo == 1) {
                    try {
                        version = checkHeader(line);
                        continue;
                    } catch (CsvLoadException e) {
                        errors.add(new LoadError(lineNo, line, e.getCode(), e.getMessage()));
                        break;
                    }
                }
                try {
                    loaded.add(parseLine(line, version));
                } catch (CsvLoadException e) {
                    errors.add(new LoadError(lineNo, line, e.getCode(), e.getMessage()));
                }
            }
        } catch (IOException e) {
            errors.add(new LoadError(-1, "", LoadError.ErrorCode.UNKNOWN_TYPE,
                    "Ошибка чтения: " + e.getMessage()));
        }
        return new LoadResult(loaded, errors);
    }

    /** Проверяет заголовок и возвращает версию схемы файла (1, 2 или 3). */
    public int checkHeader(String line) {
        String text = line.replace("\uFEFF", "").trim();
        for (int v = 1; v <= Batch.CURRENT_VERSION; v++) {
            if (CsvFormat.headerFor(v).equals(text)) {
                return v;
            }
        }
        throw new CsvLoadException(LoadError.ErrorCode.BAD_HEADER,
                "Ожидался заголовок одной из версий, актуальный: " + CsvFormat.HEADER);
    }

    /** Разбирает строку, версия определяется по числу колонок (8 = v1, 9 = v2, 10 = v3). */
    public Batch parseLine(String line) {
        String[] p = CsvFormat.split(line);
        for (int v = 1; v <= Batch.CURRENT_VERSION; v++) {
            if (p.length == CsvFormat.columnsFor(v)) {
                return parseFields(p, v);
            }
        }
        throw new CsvLoadException(LoadError.ErrorCode.WRONG_FIELD_COUNT,
                "Нужно " + CsvFormat.COLUMNS_V1 + ".." + CsvFormat.COLUMNS + " полей, есть " + p.length);
    }

    /** Разбирает строку файла версии version: число колонок должно совпадать с заголовком. */
    public Batch parseLine(String line, int version) {
        String[] p = CsvFormat.split(line);
        int expected = CsvFormat.columnsFor(version);
        if (p.length != expected) {
            throw new CsvLoadException(LoadError.ErrorCode.WRONG_FIELD_COUNT,
                    "Нужно " + expected + " полей (версия " + version + "), есть " + p.length);
        }
        return parseFields(p, version);
    }

    /** Поля -> партия. Новые поля старых версий получают значения по умолчанию (миграция v1 -> v2 -> v3). */
    private Batch parseFields(String[] p, int version) {

        String type = p[0].trim();
        int article = parseInt(p[1], "article");
        String name = p[2].trim();
        int quantity = parseInt(p[3], "quantity");
        int cell = parseInt(p[4], "cell");
        String date = p[5].trim();
        String changeDate = version >= 2 ? p[8].trim() : null;   // null -> Batch.DEFAULT_CHANGE_DATE
        String note = version >= 3 ? p[9].trim() : null;         // null -> Batch.DEFAULT_NOTE

        if (CsvFormat.TYPE_ARCHIVED.equalsIgnoreCase(type)) {
            return new ArchivedBatch(article, name, quantity, cell, date, changeDate, note);
        }
        if (CsvFormat.TYPE_IMPORTED.equalsIgnoreCase(type)) {
            return new ImportedBatch(article, name, quantity, cell, date, changeDate, note,
                    p[6].trim(), p[7].trim());
        }
        throw new CsvLoadException(LoadError.ErrorCode.UNKNOWN_TYPE,
                "Неизвестный тип: '" + type + "' (нужно imported или archived)");
    }

    private int parseInt(String raw, String fieldName) {
        String s = raw.trim();
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new CsvLoadException(LoadError.ErrorCode.BAD_NUMBER,
                    fieldName + ": не число — '" + s + "'");
        }
    }
}