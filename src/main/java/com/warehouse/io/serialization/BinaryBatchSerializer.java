package com.warehouse.io.serialization;

import com.warehouse.io.serialization.envelopes.BinaryEnvelope;
import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Бинарный файл: BinaryEnvelope (версия файла + таблица). Версия каждой партии пишется ещё и внутри
 * самой партии (Batch.writeObject), а миграция v1 -> v2 -> v3 делается в Batch.readObject.
 */
public final class BinaryBatchSerializer implements Serializer {

    @Override
    public String format() {
        return "bin";
    }

    @Override
    public void save(HashTable<Integer, Batch> table, Path file, int targetVersion) throws IOException {
        if (targetVersion < 1 || targetVersion > Batch.CURRENT_VERSION) {
            throw new IllegalArgumentException("Неподдерживаемая версия: " + targetVersion);
        }
        Batch.SERIALIZATION_VERSION.set(targetVersion);   // Batch.writeObject возьмёт версию отсюда
        try (ObjectOutputStream out = new ObjectOutputStream(
                new BufferedOutputStream(Files.newOutputStream(file)))) {
            synchronized (table) {                        // пока пишем, таблицу никто не меняет
                out.writeObject(new BinaryEnvelope(targetVersion, table));
            }
        } finally {
            Batch.SERIALIZATION_VERSION.remove();         // обязательно очищаем ThreadLocal
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public LoadedTable loadWithVersion(Path file) throws IOException {
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(file)))) {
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
                return new LoadedTable(envelope.getTable(), version);
            }
            if (obj instanceof HashTable<?, ?> legacy) {
                // Файл лабы 3: таблица без конверта = версия 1. Партии внутри мигрируют в Batch.readObject.
                return new LoadedTable((HashTable<Integer, Batch>) legacy, 1);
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
