package com.warehouse.io.serialization;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.warehouse.model.Batch;

/**
 * Миграции JSON-записей. Каждая версия - один маленький шаг, шаги применяются по цепочке
 * (v1 -> v2 -> v3 ...). Чтобы добавить версию: увеличить Batch.CURRENT_VERSION и дописать по одному case.
 * v1 -> v2: добавляется changeDate (дата изменения).
 * v2 -> v3: добавляется note (заметка).
 * Если поле есть, но заполнено неверно (не строка), бросается MigrationException с кодом BAD_FIELD.
 */
public final class JsonMigrations {

    private JsonMigrations() { }

    /** Поднимает запись из версии fromVersion до актуальной. */
    public static void upgrade(ObjectNode record, int fromVersion) throws MigrationException {
        for (int v = fromVersion; v < Batch.CURRENT_VERSION; v++) {
            switch (v) {
                case 1 -> addChangeDate(record);          // v1 -> v2
                case 2 -> addNote(record);                // v2 -> v3
                default -> throw new IllegalStateException("Нет шага миграции с версии " + v);
            }
        }
        // После миграции проверяем, что новые поля заполнены правильно (даже если файл уже актуальной версии)
        checkText(record, "changeDate");
        checkText(record, "note");
    }

    private static void checkText(ObjectNode record, String field) throws MigrationException {
        JsonNode value = record.get(field);
        if (value != null && !value.isNull() && !value.isTextual()) {
            throw new MigrationException(MigrationException.Code.BAD_FIELD,
                    "Поле " + field + " должно быть строкой, а в файле: " + value);
        }
    }

    /** Приводит запись к старой версии: убирает поля, которых в ней не было (обратная совместимость). */
    public static void downgrade(ObjectNode record, int targetVersion) {
        for (int v = Batch.CURRENT_VERSION; v > targetVersion; v--) {
            switch (v) {
                case 3 -> record.remove("note");          // v3 -> v2
                case 2 -> record.remove("changeDate");    // v2 -> v1
                default -> throw new IllegalStateException("Нет шага понижения с версии " + v);
            }
        }
    }

    private static void addChangeDate(ObjectNode record) throws MigrationException {
        fillTextField(record, "changeDate", Batch.DEFAULT_CHANGE_DATE);
    }

    private static void addNote(ObjectNode record) throws MigrationException {
        fillTextField(record, "note", Batch.DEFAULT_NOTE);
    }

    /** Новое поле: если его нет или оно пустое - значение по умолчанию; если оно не строка - ошибка. */
    private static void fillTextField(ObjectNode record, String field, String defaultValue)
            throws MigrationException {
        JsonNode value = record.get(field);
        if (value == null || value.isNull() || (value.isTextual() && value.asText().isBlank())) {
            record.put(field, defaultValue);
        } else if (!value.isTextual()) {
            throw new MigrationException(MigrationException.Code.BAD_FIELD,
                    "Поле " + field + " должно быть строкой, а в файле: " + value);
        }
    }
}
