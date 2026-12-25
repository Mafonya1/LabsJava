package com.warehouse.io.serialization;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.IOException;
import java.nio.file.Path;

public final class JsonBatchSerializer implements Serializer {

    private static final String VERSION_FIELD = "schema_version";
    private static final String ITEMS_FIELD = "items";

    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .disable(com.fasterxml.jackson.databind.DeserializationFeature.ACCEPT_FLOAT_AS_INT);

    @Override
    public String format() {
        return "json";
    }

    @Override
    public void save(HashTable<Integer, Batch> table, Path file, int targetVersion) throws IOException {
        if (targetVersion < 1 || targetVersion > Batch.CURRENT_VERSION) {
            throw new IllegalArgumentException("Неподдерживаемая версия для сохранения: " + targetVersion);
        }
        ObjectNode root = mapper.createObjectNode();
        root.put(VERSION_FIELD, targetVersion);
        ArrayNode items = root.putArray(ITEMS_FIELD);
        for (Batch batch : table.values()) {
            ObjectNode record = mapper.valueToTree(batch);
            JsonMigrations.downgrade(record, targetVersion);
            items.add(record);
        }
        mapper.writeValue(file.toFile(), root);
    }

    @Override
    public LoadedTable loadWithVersion(Path file) throws IOException {
        JsonNode root = readTree(file);

        int version;
        JsonNode items;
        if (root.isArray()) {
            // Файл, сохранённый до появления заголовка версии
            version = 1;
            items = root;
        } else if (root.isObject()) {
            JsonNode versionNode = root.get(VERSION_FIELD);
            if (versionNode == null || !versionNode.isInt()) {
                throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                        "В файле нет числового поля " + VERSION_FIELD);
            }
            version = versionNode.asInt();
            items = root.get(ITEMS_FIELD);
            if (items == null || !items.isArray()) {
                throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                        "В файле нет списка " + ITEMS_FIELD);
            }
        } else {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Файл не похож на файл склада");
        }

        if (version > Batch.CURRENT_VERSION) {
            throw new MigrationException(MigrationException.Code.VERSION_TOO_NEW,
                    "Файл создан более новой версией (v" + version
                            + "), приложение поддерживает до v" + Batch.CURRENT_VERSION);
        }
        if (version < 1) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Некорректная версия в файле: " + version);
        }

        HashTable<Integer, Batch> table = new HashTable<>();
        int number = 0;
        for (JsonNode item : items) {
            number++;
            if (!item.isObject()) {
                throw new MigrationException(MigrationException.Code.BAD_FIELD,
                        "Запись №" + number + ": ожидался объект");
            }
            try {
                JsonMigrations.upgrade((ObjectNode) item, version);   // v1 -> v2 -> v3
            } catch (MigrationException e) {
                throw new MigrationException(e.getCode(), "Запись №" + number + ": " + e.getMessage(), e);
            }
            try {
                Batch batch = mapper.treeToValue(item, Batch.class);
                if (table.get(batch.getArticle()) != null) {
                    throw new IllegalArgumentException(
                            "В файле найдены партии с одинаковым артикулом: "
                                    + batch.getArticle()
                    );
                }
                table.put(batch.getArticle(), batch);             // заново раскладываем по хеш-таблице
            } catch (JsonProcessingException | IllegalArgumentException e) {
                throw new MigrationException(MigrationException.Code.BAD_FIELD,
                        "Запись №" + number + ": неверное значение поля (" + e.getMessage() + ")", e);
            }
        }
        return new LoadedTable(table, version);
    }

    private JsonNode readTree(Path file) throws IOException {
        JsonNode root;
        try {
            root = mapper.readTree(file.toFile());
        } catch (JsonProcessingException e) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Файл повреждён или не является JSON: " + e.getOriginalMessage(), e);
        }
        if (root == null || root.isMissingNode() || root.isNull()) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE, "Файл пуст");
        }
        return root;
    }
}
