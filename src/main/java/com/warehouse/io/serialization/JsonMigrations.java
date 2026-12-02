package com.warehouse.io.serialization;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.warehouse.model.Batch;

/**
 * Миграции JSON-записей. Каждая версия - один маленький шаг, шаги применяются по цепочке
 * (v1 -> v2 -> v3 ...). Чтобы добавить версию: увеличить Batch.CURRENT_VERSION и дописать по одному case.
 */
public final class JsonMigrations {

    private JsonMigrations() { }

    /** Поднимает запись из версии fromVersion до актуальной. */
    public static void upgrade(ObjectNode record, int fromVersion) {
        for (int v = fromVersion; v < Batch.CURRENT_VERSION; v++) {
            switch (v) {
                case 1 -> addChangeDate(record);          // v1 -> v2
                default -> throw new IllegalStateException("Нет шага миграции с версии " + v);
            }
        }
    }

    /** Приводит запись к старой версии: убирает поля, которых в ней не было (обратная совместимость). */
    public static void downgrade(ObjectNode record, int targetVersion) {
        for (int v = Batch.CURRENT_VERSION; v > targetVersion; v--) {
            switch (v) {
                case 2 -> record.remove("changeDate");    // v2 -> v1
                default -> throw new IllegalStateException("Нет шага понижения с версии " + v);
            }
        }
    }

    private static void addChangeDate(ObjectNode record) {
        JsonNode value = record.get("changeDate");
        if (value == null || value.isNull() || value.asText().isBlank()) {
            record.put("changeDate", Batch.DEFAULT_CHANGE_DATE);
        }
    }
}
