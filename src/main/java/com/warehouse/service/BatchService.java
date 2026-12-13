package com.warehouse.service;

import com.warehouse.io.CsvLoader;
import com.warehouse.io.CsvSaver;
import com.warehouse.io.LoadError;
import com.warehouse.io.LoadResult;
import com.warehouse.model.Batch;
import com.warehouse.model.Editable;
import com.warehouse.model.ImportedBatch;
import com.warehouse.structure.HashTable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;


public final class BatchService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private HashTable<Integer, Batch> store = new HashTable<>();
    private final CsvLoader loader = new CsvLoader();
    private final CsvSaver saver = new CsvSaver();

    //Заменяет текущую таблицу на загруженную из файла
    public void setStorage(HashTable<Integer, Batch> loadedStorage) {
        this.store = (loadedStorage != null) ? loadedStorage : new HashTable<>();
    }

    public LoadResult load(Path file) {
        LoadResult result = loader.load(file);
        List<Batch> accepted = new ArrayList<>();
        List<LoadError> errors = new ArrayList<>(result.errors());
        for (Batch b : result.loaded()) {
            List<String> problems = validateBatch(b);
            if (problems.isEmpty()) {
                accepted.add(b);
            } else {
                errors.add(new LoadError(-1, b.toString(),
                        LoadError.ErrorCode.BAD_FIELD, String.join("; ", problems)));
            }
        }
        addAll(accepted);
        return new LoadResult(accepted, errors);
    }

    /** Кладёт в таблицу пачку партий (из файла или сгенерированных). */
    public void addAll(List<Batch> batches) {
        for (Batch b : batches) {
            store.put(b.getArticle(), b);
        }
    }

    /**
     * Заменяет таблицу на загруженную, но только если все записи валидны.
     * Возвращает ошибки; если они есть — таблица не заменяется.
     */
    public LoadResult setStorageValidated(HashTable<Integer, Batch> loadedStorage) {
        if (loadedStorage == null) {
            this.store = new HashTable<>();
            return new LoadResult(List.of(), List.of());
        }

        List<Batch> valid = new ArrayList<>();
        List<LoadError> errors = new ArrayList<>();
        for (Batch b : loadedStorage.values()) {
            List<String> problems = validateBatch(b);
            if (problems.isEmpty()) {
                valid.add(b);
            } else {
                errors.add(new LoadError(-1, b.toString(),
                        LoadError.ErrorCode.BAD_FIELD, String.join("; ", problems)));
            }
        }

        if (errors.isEmpty()) {
            this.store = loadedStorage;          // всё валидно — заменяем
        }
        return new LoadResult(valid, errors);    // при ошибках store не тронут
    }

    public void save(Path file, int targetVersion) throws IOException {
        saver.save(findAll(), file, targetVersion);
    }

    public void add(Batch b) {
        if (!(b instanceof Editable e)) {
            throw new IllegalArgumentException("Добавлять можно только редактируемые типы");
        }
        List<String> errors = e.validate();
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));
        if (store.get(b.getArticle()) != null) {
            throw new IllegalArgumentException("Партия с артикулом " + b.getArticle() + " уже существует");
        }
        store.put(b.getArticle(), b);
    }

    public void update(Batch b) {
        Batch existing = store.get(b.getArticle());
        if (existing == null) throw new IllegalArgumentException("Партия не найдена");
        if (!(existing instanceof Editable)) throw new IllegalStateException("Партия read-only");
        if (!(b instanceof Editable e)) throw new IllegalArgumentException("Должен быть Editable");
        List<String> errors = e.validate();
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));

        Batch updated = b;
        if (b instanceof ImportedBatch imported) {
            // партию изменили - запоминаем когда (поле changeDate, добавленное в версии 2)
            updated = imported.withChangeDate(LocalDate.now().format(DATE_FORMAT));
        }
        store.put(updated.getArticle(), updated);
    }

    public void delete(int article) { store.remove(article); }

    public Batch find(int article) { return store.get(article); }

    /** Все партии списком. Обходим ячейки напрямую, чтобы не портить статистику проб. */
    public List<Batch> findAll() {
        List<Batch> result = new ArrayList<>();
        for (int i = 0; i < store.getCapacity(); i++) {
            if (store.getSlotState(i) == HashTable.SlotState.OCCUPIED) {
                result.add(store.getValueAt(i));
            }
        }
        return result;
    }

    public List<String> validateBatch(Batch b) {
        if (b instanceof com.warehouse.model.Editable e) {
            return e.validate();
        }
        if (b instanceof com.warehouse.model.ArchivedBatch ab) {
            return ab.validate();          // метод нужно добавить в ArchivedBatch (см. ниже)
        }
        return List.of();
    }

    public HashTable<Integer, Batch> getTable() { return store; }
}
