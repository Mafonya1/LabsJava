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

    // ===================== модель =====================

    @Test
    @DisplayName("Модель: каждое поле ImportedBatch лежит на своём месте (порядок аргументов конструктора)")
    void imported_batch_keeps_each_field_in_its_place() {
        ImportedBatch b = new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "05.03.2026", "Китай", "CN-1");
        assertEquals("01.01.2026", b.getArrivalDate());
        assertEquals("05.03.2026", b.getChangeDate());
        assertEquals("Китай", b.getCountry());
        assertEquals("CN-1", b.getCustomsCode());
    }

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
    @DisplayName("JSON: файл версии 1 мигрирует до актуальной, дата изменения по умолчанию")
    void json_v1_fixture_migrates_to_v2_with_default_change_date() throws Exception {
        LoadedTable loaded = new JsonBatchSerializer().loadWithVersion(fixture("/batches-v1.json"));

        assertEquals(1, loaded.sourceVersion());
        assertTrue(loaded.isOldVersion());
        assertEquals(3, loaded.table().size());
        assertAllHaveDefaultChangeDate(loaded.table());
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
    @DisplayName("Обратная совместимость: сохранение в версию 1 пишет schema_version=1 и не пишет changeDate")
    void json_saved_as_v1_has_no_change_date() throws IOException {
        Path file = tmp.resolve("v1.json");
        new JsonBatchSerializer().save(sampleV2(), file, 1);

        JsonNode root = new ObjectMapper().readTree(file.toFile());

        assertEquals(1, root.get("schema_version").asInt());
        for (JsonNode item : root.get("items")) {
            assertFalse(item.has("changeDate"));
        }
    }

    @Test
    @DisplayName("Обратная совместимость: файл, сохранённый в v1, читается заново, дата изменения по умолчанию")
    void json_v1_saved_file_loads_back_with_default_change_date() throws IOException {
        Path file = tmp.resolve("v1.json");
        JsonBatchSerializer s = new JsonBatchSerializer();

        s.save(sampleV2(), file, 1);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(1, loaded.sourceVersion());
        assertAllHaveDefaultChangeDate(loaded.table());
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
    @DisplayName("Шаг миграции не затирает уже заполненную дату изменения")
    void json_upgrade_step_keeps_existing_change_date() throws MigrationException {
        ObjectNode record = new ObjectMapper().createObjectNode();
        record.put("changeDate", "05.03.2026");

        JsonMigrations.upgrade(record, 1);

        assertEquals("05.03.2026", record.get("changeDate").asText());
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
    @DisplayName("Ошибка: объект без поля schema_version даёт BROKEN_FILE")
    void json_file_without_schema_version_is_broken() throws IOException {
        Path file = tmp.resolve("noversion.json");
        Files.writeString(file, "{\"items\": []}");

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
    @DisplayName("BIN: файл, сохранённый в версию 1, мигрирует до актуальной, дата изменения по умолчанию")
    void bin_saved_as_v1_migrates_to_v2_with_default_change_date() throws IOException {
        Path file = tmp.resolve("v1.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV2(), file, 1);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(1, loaded.sourceVersion());
        assertTrue(loaded.isOldVersion());
        assertAllHaveDefaultChangeDate(loaded.table());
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
    @DisplayName("BIN: после сохранения в v1 версия следующего сохранения снова актуальная (ThreadLocal очищается)")
    void bin_version_does_not_leak_between_saves() throws IOException {
        BinaryBatchSerializer s = new BinaryBatchSerializer();
        Path v1 = tmp.resolve("v1.bin");
        Path v2 = tmp.resolve("v2.bin");

        s.save(sampleV2(), v1, 1);
        s.save(sampleV2(), v2);

        assertEquals(sampleV2(), s.load(v2));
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
    @DisplayName("CSV: файл версии 1 (8 колонок) загружается, дата изменения по умолчанию")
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
        }
    }

    // ===================== смысл поля changeDate =====================

    @Test
    @DisplayName("Сервис: новая партия имеет дату изменения по умолчанию")
    void new_batch_has_default_change_date() {
        BatchService service = new BatchService();
        service.add(new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "Китай", "CN-1"));

        assertEquals(Batch.DEFAULT_CHANGE_DATE, service.find(1).getChangeDate());
    }

    @Test
    @DisplayName("Сервис: после изменения партии в дату изменения записывается сегодняшняя дата")
    void update_stores_today_as_change_date() {
        BatchService service = new BatchService();
        service.add(new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "Китай", "CN-1"));

        service.update(new ImportedBatch(1, "Болт", 99, 5, "01.01.2026", "Китай", "CN-1"));

        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        assertEquals(today, service.find(1).getChangeDate());
        assertEquals(99, service.find(1).getQuantity());
    }

    // ===================== версия 3: поле note (заметка), поэтапная миграция =====================

    /** Таблица v3: у партий заполнены и дата изменения, и заметка. */
    private static HashTable<Integer, Batch> sampleV3() {
        HashTable<Integer, Batch> t = new HashTable<>();
        t.put(1, new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "05.03.2026", "Хрупкое", "Китай", "CN-1"));
        t.put(2, new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026", "06.03.2026", "Списать в мае"));
        return t;
    }

    @Test
    @DisplayName("v3: актуальная версия схемы равна 3")
    void current_version_is_3() {
        assertEquals(3, Batch.CURRENT_VERSION);
    }

    @Test
    @DisplayName("Модель: запись без заметки получает значение по умолчанию, а не null")
    void batch_without_note_gets_default_not_null() {
        assertEquals(Batch.DEFAULT_NOTE,
                new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", "05.03.2026", "Китай", "CN-1").getNote());
        assertEquals(Batch.DEFAULT_NOTE, new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026").getNote());
        assertEquals(Batch.DEFAULT_NOTE,
                new ArchivedBatch(2, "Гайка", 20, 6, "02.01.2026", "06.03.2026", "  ").getNote());
    }

    @Test
    @DisplayName("JSON: файл v1 мигрирует по шагам v1 -> v2 -> v3: обе новые колонки по умолчанию")
    void json_v1_fixture_migrates_step_by_step_to_v3() throws Exception {
        LoadedTable loaded = new JsonBatchSerializer().loadWithVersion(fixture("/batches-v1.json"));

        assertEquals(1, loaded.sourceVersion());
        for (Batch b : loaded.table().values()) {
            assertEquals(Batch.DEFAULT_CHANGE_DATE, b.getChangeDate());
            assertEquals(Batch.DEFAULT_NOTE, b.getNote());
        }
    }

    @Test
    @DisplayName("JSON: файл v2 мигрирует до v3: дата изменения сохраняется, заметка по умолчанию")
    void json_v2_fixture_migrates_to_v3() throws Exception {
        LoadedTable loaded = new JsonBatchSerializer().loadWithVersion(fixture("/batches-v2.json"));

        assertEquals(2, loaded.sourceVersion());
        assertTrue(loaded.isOldVersion());
        assertEquals("05.03.2026", loaded.table().get(101).getChangeDate());
        assertEquals("06.03.2026", loaded.table().get(102).getChangeDate());
        for (Batch b : loaded.table().values()) {
            assertEquals(Batch.DEFAULT_NOTE, b.getNote());
        }
    }

    @Test
    @DisplayName("JSON: roundtrip v3 сохраняет заметку")
    void json_v3_roundtrip_keeps_note() throws IOException {
        Path file = tmp.resolve("v3.json");
        JsonBatchSerializer s = new JsonBatchSerializer();

        s.save(sampleV3(), file);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(3, loaded.sourceVersion());
        assertFalse(loaded.isOldVersion());
        assertEquals(sampleV3(), loaded.table());
    }

    @Test
    @DisplayName("Downgrade: JSON в v2 содержит дату изменения, но теряет заметку")
    void json_saved_as_v2_has_change_date_but_no_note() throws IOException {
        Path file = tmp.resolve("v2.json");
        new JsonBatchSerializer().save(sampleV3(), file, 2);

        JsonNode root = new ObjectMapper().readTree(file.toFile());

        assertEquals(2, root.get("schema_version").asInt());
        for (JsonNode item : root.get("items")) {
            assertTrue(item.has("changeDate"));
            assertFalse(item.has("note"));
        }
        LoadedTable back = new JsonBatchSerializer().loadWithVersion(file);
        assertEquals("05.03.2026", back.table().get(1).getChangeDate());
        assertEquals(Batch.DEFAULT_NOTE, back.table().get(1).getNote());
    }

    @Test
    @DisplayName("Downgrade: JSON в v1 теряет и дату изменения, и заметку")
    void json_saved_as_v1_loses_both_new_fields() throws IOException {
        Path file = tmp.resolve("v1.json");
        new JsonBatchSerializer().save(sampleV3(), file, 1);

        for (JsonNode item : new ObjectMapper().readTree(file.toFile()).get("items")) {
            assertFalse(item.has("changeDate"));
            assertFalse(item.has("note"));
        }
    }

    @Test
    @DisplayName("Шаг миграции v2 -> v3 добавляет только заметку и не трогает дату изменения")
    void json_upgrade_step_2_to_3_adds_only_note() throws MigrationException {
        ObjectNode record = new ObjectMapper().createObjectNode();
        record.put("changeDate", "05.03.2026");

        JsonMigrations.upgrade(record, 2);

        assertEquals("05.03.2026", record.get("changeDate").asText());
        assertEquals(Batch.DEFAULT_NOTE, record.get("note").asText());
    }

    @Test
    @DisplayName("Ошибка при миграции: заметка не строка (число) даёт BAD_FIELD с номером записи")
    void json_note_of_wrong_type_is_bad_field() throws IOException {
        Path file = tmp.resolve("badnote.json");
        Files.writeString(file, "{\"schema_version\": 3, \"items\": [{\"type\": \"archived\", \"article\": 1, "
                + "\"name\": \"x\", \"quantity\": 1, \"cell\": 1, \"arrivalDate\": \"d\", \"changeDate\": \"d\", "
                + "\"note\": 42}]}");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new JsonBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BAD_FIELD, ex.getCode());
        assertTrue(ex.getMessage().contains("№1"));
    }

    @Test
    @DisplayName("Ошибка при миграции: в файле v1 дата изменения неверного типа (объект) даёт BAD_FIELD")
    void json_change_date_of_wrong_type_during_migration_is_bad_field() throws IOException {
        Path file = tmp.resolve("badchange.json");
        Files.writeString(file, "{\"schema_version\": 1, \"items\": [{\"type\": \"archived\", \"article\": 1, "
                + "\"name\": \"x\", \"quantity\": 1, \"cell\": 1, \"arrivalDate\": \"d\", \"changeDate\": {\"a\": 1}}]}");

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new JsonBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BAD_FIELD, ex.getCode());
    }

    @Test
    @DisplayName("BIN: файл v2 мигрирует до v3: дата изменения сохраняется, заметка по умолчанию")
    void bin_saved_as_v2_migrates_to_v3() throws IOException {
        Path file = tmp.resolve("v2.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV3(), file, 2);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(2, loaded.sourceVersion());
        assertEquals("05.03.2026", loaded.table().get(1).getChangeDate());
        assertEquals(Batch.DEFAULT_NOTE, loaded.table().get(1).getNote());
    }

    @Test
    @DisplayName("BIN: файл v1 мигрирует по шагам до v3: обе новые колонки по умолчанию")
    void bin_saved_as_v1_migrates_to_v3() throws IOException {
        Path file = tmp.resolve("v1.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV3(), file, 1);
        LoadedTable loaded = s.loadWithVersion(file);

        assertEquals(1, loaded.sourceVersion());
        for (Batch b : loaded.table().values()) {
            assertEquals(Batch.DEFAULT_CHANGE_DATE, b.getChangeDate());
            assertEquals(Batch.DEFAULT_NOTE, b.getNote());
        }
    }

    @Test
    @DisplayName("BIN: roundtrip v3 сохраняет заметку")
    void bin_v3_roundtrip_keeps_note() throws IOException {
        Path file = tmp.resolve("v3.bin");
        BinaryBatchSerializer s = new BinaryBatchSerializer();

        s.save(sampleV3(), file);

        assertEquals(sampleV3(), s.load(file));
    }

    @Test
    @DisplayName("Ошибка: обрезанный BIN-файл даёт BROKEN_FILE")
    void bin_truncated_file_is_broken() throws IOException {
        Path file = tmp.resolve("cut.bin");
        new BinaryBatchSerializer().save(sampleV3(), file);
        byte[] bytes = Files.readAllBytes(file);
        Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length / 2));

        MigrationException ex = assertThrows(MigrationException.class,
                () -> new BinaryBatchSerializer().load(file));

        assertEquals(MigrationException.Code.BROKEN_FILE, ex.getCode());
    }

    @Test
    @DisplayName("Сохранение в несуществующую версию запрещено")
    void save_to_unknown_version_is_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new JsonBatchSerializer().save(sampleV3(), tmp.resolve("x.json"), 4));
        assertThrows(IllegalArgumentException.class,
                () -> new BinaryBatchSerializer().save(sampleV3(), tmp.resolve("x.bin"), 0));
    }

    @Test
    @DisplayName("CSV: roundtrip v3 сохраняет дату изменения и заметку")
    void csv_v3_roundtrip_keeps_note() throws IOException {
        Path file = tmp.resolve("v3.csv");
        List<Batch> original = List.copyOf(sampleV3().values());

        new CsvSaver().save(original, file);
        LoadResult result = new CsvLoader().load(file);

        assertTrue(result.errors().isEmpty());
        assertEquals(original, result.loaded());
    }

    @Test
    @DisplayName("CSV: файл v2 (9 колонок) загружается, заметка по умолчанию")
    void csv_v2_file_gets_default_note() throws IOException {
        Path file = tmp.resolve("v2.csv");
        new CsvSaver().save(List.copyOf(sampleV3().values()), file, 2);

        assertEquals(CsvFormat.HEADER_V2, Files.readAllLines(file).getFirst());
        LoadResult result = new CsvLoader().load(file);

        assertTrue(result.errors().isEmpty());
        for (Batch b : result.loaded()) {
            assertEquals(Batch.DEFAULT_NOTE, b.getNote());
            assertNotEquals(Batch.DEFAULT_CHANGE_DATE, b.getChangeDate());
        }
    }

    @Test
    @DisplayName("Сервис: при изменении партии заметка сохраняется, а дата изменения обновляется")
    void update_keeps_note() {
        BatchService service = new BatchService();
        service.add(new ImportedBatch(1, "Болт", 10, 5, "01.01.2026", null, "Хрупкое", "Китай", "CN-1"));

        service.update(new ImportedBatch(1, "Болт", 99, 5, "01.01.2026", null, "Хрупкое", "Китай", "CN-1"));

        assertEquals("Хрупкое", service.find(1).getNote());
        assertNotEquals(Batch.DEFAULT_CHANGE_DATE, service.find(1).getChangeDate());
    }

    @Test
    @DisplayName("JSON: roundtrip сохраняет непустые changeDate и note")
    void json_roundtrip_keeps_non_default_new_fields() throws IOException {
        Path file = tmp.resolve("full.json");
        HashTable<Integer, Batch> original = new HashTable<>();
        original.put(1, new ImportedBatch(1, "Болт", 10, 5, "01.01.2026",
                "05.03.2026", "Хрупкое", "Китай", "CN-1"));

        JsonBatchSerializer s = new JsonBatchSerializer();
        s.save(original, file);

        assertEquals(original, s.load(file));
    }

    @Test
    @DisplayName("BIN: roundtrip сохраняет непустые changeDate и note")
    void bin_roundtrip_keeps_non_default_new_fields() throws IOException {
        Path file = tmp.resolve("full.bin");
        HashTable<Integer, Batch> original = new HashTable<>();
        original.put(1, new ImportedBatch(1, "Болт", 10, 5, "01.01.2026",
                "05.03.2026", "Хрупкое", "Китай", "CN-1"));

        BinaryBatchSerializer s = new BinaryBatchSerializer();
        s.save(original, file);

        assertEquals(original, s.load(file));
    }
}
