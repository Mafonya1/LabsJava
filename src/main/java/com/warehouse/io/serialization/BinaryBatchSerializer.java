package com.warehouse.io.serialization;

import com.warehouse.io.serialization.envelopes.BinaryEnvelope;
import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BinaryBatchSerializer implements Serializer {

    private static LoadedTable checked(HashTable<?, ?> table, int version) throws IOException {
        var seen = new java.util.HashSet<Integer>();
        for (int i = 0; i < table.getCapacity(); i++) {
            if (table.getSlotState(i) != HashTable.SlotState.OCCUPIED) continue;
            if (!(table.getValueAt(i) instanceof Batch batch) ||
                    !(table.getKeyAt(i) instanceof Integer key) ||
                    key != batch.getArticle() || !seen.add(key))
                throw new InvalidObjectException("Неверная запись в таблице");
        }
        @SuppressWarnings("unchecked")
        var typed = (HashTable<Integer, Batch>)table;
        return new LoadedTable(typed, version);
    }

    @Override
    public String format() {
        return "bin";
    }

    @Override
    public void save(HashTable<Integer, Batch> table, Path file, int targetVersion) throws IOException {
        if (targetVersion < 1 || targetVersion > Batch.CURRENT_VERSION) {
            throw new IllegalArgumentException("Неподдерживаемая версия: " + targetVersion);
        }
        Batch.SERIALIZATION_VERSION.set(targetVersion);
        try (ObjectOutputStream out = new ObjectOutputStream(
                new BufferedOutputStream(Files.newOutputStream(file)))) {
            synchronized (table) {                        // пока пишем, таблицу никто не меняет
                out.writeObject(new BinaryEnvelope(targetVersion, table));
            }
        } finally {
            Batch.SERIALIZATION_VERSION.remove();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public LoadedTable loadWithVersion(Path file) throws IOException {
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(file)))) {
            in.setObjectInputFilter(java.io.ObjectInputFilter.Config.createFilter(
                    "maxdepth=16;maxarray=4194304;maxrefs=5000000;" +
                    "com.warehouse.io.serialization.envelopes.BinaryEnvelope;" +
                    "com.warehouse.structure.HashTable;com.warehouse.structure.HashTable$SlotState;" +
                    "com.warehouse.model.Batch;com.warehouse.model.ImportedBatch;com.warehouse.model.ArchivedBatch;" +
                    "java.lang.Object;java.lang.Integer;java.lang.Number;java.lang.Enum;java.lang.String;!*"));
            Object obj = in.readObject();

            if (obj instanceof BinaryEnvelope envelope) {
                int version = envelope.getSchemaVersion();
                if (version > Batch.CURRENT_VERSION) {
                    throw new MigrationException(MigrationException.Code.VERSION_TOO_NEW,
                            "Файл создан более новой версией (v" + version
                                    + "), приложение поддерживает до v" + Batch.CURRENT_VERSION);
                }
                if (version < 1) {
                    throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                            "Некорректная версия в файле: " + version);
                }
                if (envelope.getTable() == null) throw new InvalidObjectException("Нет таблицы");
                return checked(envelope.getTable(), version);
            }
            if (obj instanceof HashTable<?, ?> legacy) {
                // Файл лабы 3: таблица без конверта = версия 1
                return checked(legacy, 1);
            }
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Файл не является BIN-файлом склада");
        } catch (ClassNotFoundException e) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "В файле неизвестный класс: " + e.getMessage(), e);
        } catch (InvalidClassException e) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Файл создан несовместимой версией классов (serialVersionUID): " + e.getMessage(), e);
        } catch (InvalidObjectException | ClassCastException e) {
            throw new MigrationException(MigrationException.Code.BAD_FIELD,
                    "Неверно заполненное поле в записи: " + e.getMessage(), e);
        } catch (StreamCorruptedException | EOFException e) {
            throw new MigrationException(MigrationException.Code.BROKEN_FILE,
                    "Файл повреждён, обрезан или не является BIN-файлом", e);
        }
    }
}
