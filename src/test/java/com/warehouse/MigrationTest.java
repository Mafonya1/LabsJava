package com.warehouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.warehouse.io.CsvFormat;
import com.warehouse.io.CsvLoader;
import com.warehouse.io.CsvSaver;
import com.warehouse.io.LoadResult;
import com.warehouse.io.serialization.BinaryBatchSerializer;
import com.warehouse.io.serialization.JsonBatchSerializer;
import com.warehouse.io.serialization.JsonMigrations;
import com.warehouse.io.serialization.LoadedTable;
import com.warehouse.io.serialization.MigrationException;
import com.warehouse.io.serialization.envelopes.BinaryEnvelope;
import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.ImportedBatch;
import com.warehouse.service.BatchService;
import com.warehouse.structure.HashTable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Тесты лабы 4: поля changeDate (v2) и note (v3), версии файлов, миграция v1 -> v2 -> v3, понижение версии, ошибки. */
class MigrationTest {

    @TempDir Path tmp;

    /** Таблица в актуальной версии: у обеих партий дата изменения заполнена. */
    private static HashTable<Integer, Batch> sampleV2() {
        HashTable<Integer, Batch> t = new HashTable<>();
        t.put(1, new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "05.03.2026", "Китай", "CN-1"));
        t.put(2, new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026", "06.03.2026"));
        return t;
    }

    private Path fixture(String name) throws Exception {
        return Path.of(getClass().getResource(name).toURI());
    }

    private static void assertAllHaveDefaultChangeDate(HashTable<Integer, Batch> table) {
        for (Batch b : table.values()) {
            assertEquals(Batch.DEFAULT_CHANGE_DATE, b.getChangeDate(), "артикул " + b.getArticle());
        }
    }

    private static void assertAllHaveDefaultNote(HashTable<Integer, Batch> table) {
        for (Batch b : table.values()) {
            assertEquals(Batch.DEFAULT_NOTE, b.getNote(), "артикул " + b.getArticle());
        }
    }

    // ===================== модель =====================

    @Test
    @DisplayName("Модель: запись без даты изменения получает значение по умолчанию, а не null")
    void batch_without_change_date_gets_default_not_null() {
        assertEquals(Batch.DEFAULT_CHANGE_DATE,
                new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "Китай", "CN-1").getChangeDate());
        assertEquals(Batch.DEFAULT_CHANGE_DATE, new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026").getChangeDate());
        assertEquals(Batch.DEFAULT_CHANGE_DATE,
                new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026", null).getChangeDate());
    }

    // ===================== JSON =====================

    @Test
    @DisplayName("JSON: файл версии 1 мигрирует до актуальной, дата изменения и заметки по умолчанию")
    void json_v1_fixture_migrates_to_v2_with_default_change_date() throws Exception {
        LoadedTable loaded = new JsonBatchSerializer().loadWithVersion(fixture("/batches-v1.json"));

        assertEquals(1, loaded.sourceVersion());
        assertTrue(loaded.isOldVersion());
        assertEquals(3, loaded.table().size());
        assertAllHaveDefaultChangeDate(loaded.table());
        assertAllHaveDefaultNote(loaded.table());
    }

    @Test
    @DisplayName("JSON: старый файл без schema_version (просто список, как в лабе 3) читается как версия 1")
    void json_legacy_array_is_read_as_v1() throws Exception {
        LoadedTable loaded = new JsonBatchSerializer().loadWithVersion(fixture("/batches-legacy.json"));

        assertEquals(1, loaded.sourceVersion());
        assertEquals(2, loaded.table().size());
        assertAllHaveDefaultChangeDate(loaded.table());
    }

    @Test
    @DisplayName("JSON: roundtrip актуальной версии сохраняет дату изменения")
    void json_v2_roundtrip_keeps_change_date() throws IOException {
        Path file = tmp.resolve("v2.json");
        JsonBatchSerializer s = new JsonBatchSerializer();

        s.save(sampleV2(), file);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(Batch.CURRENT_VERSION, loaded.sourceVersion());
        assertEquals(sampleV2(), loaded.table());
    }

    @Test
    @DisplayName("JSON: в файле есть поле schema_version с актуальной версией")
    void json_saved_file_has_schema_version_field() throws IOException {
        Path file = tmp.resolve("v2.json");
        new JsonBatchSerializer().save(sampleV2(), file);

        JsonNode root = new ObjectMapper().readTree(file.toFile());

        assertEquals(Batch.CURRENT_VERSION, root.get("schema_version").asInt());
    }

    @Test
    @DisplayName("Шаг миграции v1 -> v2 добавляет дату изменения по умолчанию")
    void json_upgrade_step_adds_default_when_field_missing() throws MigrationException {
        ObjectNode record = new ObjectMapper().createObjectNode();
        record.put("article", 1);

        JsonMigrations.upgrade(record, 1);

        assertEquals(Batch.DEFAULT_CHANGE_DATE, record.get("changeDate").asText());
    }

    @Test
    @DisplayName("Шаг миграции v2 -> v3 добавляет заметки по умолчанию")
    void json_upgrade_step_adds_default_note() throws MigrationException {
        ObjectNode record = new ObjectMapper().createObjectNode();
        record.put("article", 1);

        JsonMigrations.upgrade(record, 2);

        assertEquals(Batch.DEFAULT_NOTE, record.get("note").asText());
    }

    @Test
    @DisplayName("Ошибка: JSON из будущего (schema_version больше актуальной) даёт VERSION_TOO_NEW")
    void json_future_version_is_rejected_with_code() throws IOException {
        Path file = tmp.resolve("future.json");
        Files.writeString(file, "{\"schema_version\": 999, \"items\": []}");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new JsonBatchSerializer().load(file));

        assertEquals(MigrationException.Code.VERSION_TOO_NEW, ex.getCode());
    }

    @Test
    @DisplayName("Ошибка: повреждённый JSON даёт BROKEN_FILE")
    void json_broken_file_is_reported_with_code() throws IOException {
        Path file = tmp.resolve("broken.json");
        Files.writeString(file, "{ это не json");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new JsonBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BROKEN_FILE, ex.getCode());
    }

    @Test
    @DisplayName("Ошибка: неверное значение поля (строка вместо числа) даёт BAD_FIELD с номером записи")
    void json_bad_field_value_is_reported_with_code() throws IOException {
        Path file = tmp.resolve("badfield.json");
        Files.writeString(file, "{\"schema_version\": 2, \"items\": [{\"type\": \"archived\", \"article\": 1, "
                + "\"name\": \"x\", \"quantity\": \"abc\", \"cell\": 1, \"arrivalDate\": \"d\", \"changeDate\": \"d\"}]}");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new JsonBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BAD_FIELD, ex.getCode());
        assertTrue(ex.getMessage().contains("№1"));
    }

    // ===================== бинарный формат (Serializable) =====================

    @Test
    @DisplayName("BIN: файл, сохранённый в версию 1, мигрирует до актуальной, дата изменения и заметки по умолчанию")
    void bin_saved_as_v1_migrates_to_v2_with_default_change_date_note() throws IOException {
        Path file = tmp.resolve("v1.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV2(), file, 1);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(1, loaded.sourceVersion());
        assertTrue(loaded.isOldVersion());
        assertAllHaveDefaultChangeDate(loaded.table());
        assertAllHaveDefaultNote(loaded.table());
    }

    @Test
    @DisplayName("BIN: roundtrip актуальной версии сохраняет дату изменения")
    void bin_v2_roundtrip_keeps_change_date() throws IOException {
        Path file = tmp.resolve("v2.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV2(), file);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(Batch.CURRENT_VERSION, loaded.sourceVersion());
        assertFalse(loaded.isOldVersion());
        assertEquals(sampleV2(), loaded.table());
    }

    @Test
    @DisplayName("BIN: файл лабы 3 (таблица без конверта версии) читается как версия 1")
    void bin_file_without_envelope_is_read_as_v1() throws IOException {
        Path file = tmp.resolve("legacy.bin");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(sampleV2());
        }

        LoadedTable loaded = new BinaryBatchSerializer().loadWithVersion(file);

        assertEquals(1, loaded.sourceVersion());
        assertEquals(2, loaded.table().size());
    }

    @Test
    @DisplayName("Ошибка: BIN из будущего (версия в конверте больше актуальной) даёт VERSION_TOO_NEW")
    void bin_future_version_is_rejected_with_code() throws IOException {
        Path file = tmp.resolve("future.bin");
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(file))) {
            out.writeObject(new BinaryEnvelope(999, sampleV2()));
        }

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new BinaryBatchSerializer().load(file));

        assertEquals(MigrationException.Code.VERSION_TOO_NEW, ex.getCode());
    }

    @Test
    @DisplayName("Ошибка: текст под видом BIN даёт BROKEN_FILE")
    void bin_garbage_is_reported_with_code() throws IOException {
        Path file = tmp.resolve("garbage.bin");
        Files.writeString(file, "это не бинарный файл");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new BinaryBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BROKEN_FILE, ex.getCode());
    }

    // ===================== CSV =====================

    @Test
    @DisplayName("CSV: roundtrip актуальной версии сохраняет все колонки")
    void csv_v3_roundtrip_keeps_all_columns() throws IOException {
        Path file = tmp.resolve("v2.csv");
        List<Batch> original = List.of(
                new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "05.03.2026", "Китай", "CN-1"),
                new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026", "06.03.2026"));

        new CsvSaver().save(original, file);
        LoadResult result = new CsvLoader().load(file);

        assertTrue(result.errors().isEmpty());
        assertEquals(original, result.loaded());
    }

    @Test
    @DisplayName("CSV: файл версии 1 (8 колонок) загружается, дата изменения и заметки по умолчанию")
    void csv_v1_file_gets_default_change_date() throws IOException {
        Path file = tmp.resolve("v1.csv");
        Files.writeString(file, """
                type;article;name;quantity;cell;arrivalDate;country;customsCode
                imported;1;Болт;10;5;01.01.2026;Китай;CN-1
                archived;2;Гайка;20;6;02.01.2026;;
                """);

        LoadResult result = new CsvLoader().load(file);

        assertTrue(result.errors().isEmpty());
        assertEquals(2, result.loaded().size());
        for (Batch b : result.loaded()) {
            assertEquals(Batch.DEFAULT_CHANGE_DATE, b.getChangeDate());
            assertEquals(Batch.DEFAULT_NOTE, b.getNote());
        }
    }
}