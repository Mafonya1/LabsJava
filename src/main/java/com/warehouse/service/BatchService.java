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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;


@Service
public class BatchService {

    private final List<Consumer<String>> changeListeners = new CopyOnWriteArrayList<>();

    public void addChangeListener(Consumer<String> listener) { changeListeners.add(listener); }
    public void removeChangeListener(Consumer<String> listener) { changeListeners.remove(listener); }
    private void notifyChanged(String operation) { for (Consumer<String> listener : changeListeners) listener.accept(operation); }

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private HashTable<Integer, Batch> store = new HashTable<>();
    private final CsvLoader loader = new CsvLoader();
    private final CsvSaver saver = new CsvSaver();

    //Заменяет текущую таблицу на загруженную из файла
    public synchronized void setStorage(HashTable<Integer, Batch> loadedStorage) {
        this.store = (loadedStorage != null) ? loadedStorage : new HashTable<>();
        notifyChanged("замена хранилища");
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

    public static final class Conflict extends IllegalArgumentException {
        public Conflict(int article) { super("Партия с артикулом " + article + " уже существует"); }
    }

    public static final class Missing extends IllegalArgumentException {
        public Missing(int article) { super("Партия не найдена: " + article); }
    }

    public synchronized void addAll(List<Batch> batches) {
        var seen = new java.util.HashSet<Integer>();
        for (Batch batch : batches) {
            if (batch == null) throw new IllegalArgumentException("Пустая запись");
            var errors = validateBatch(batch);
            if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));
            int key = batch.getArticle();
            if (!seen.add(key) || store.get(key) != null) throw new Conflict(key);
        }
        for (Batch b : batches) {
            store.put(b.getArticle(), b);
        }
        if (!batches.isEmpty()) notifyChanged("добавление записей");
    }

    /**
     * Заменяет таблицу на загруженную, но только если все записи валидны.
     * Возвращает ошибки; если они есть — таблица не заменяется.
     */
    public synchronized LoadResult setStorageValidated(HashTable<Integer, Batch> loadedStorage) {
        if (loadedStorage == null) {
            setStorage(null);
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
            notifyChanged("импорт");
        }
        return new LoadResult(valid, errors);    // при ошибках store не тронут
    }

    public void save(Path file, int targetVersion) throws IOException {
        saver.save(findAll(), file, targetVersion);
    }

    public synchronized void add(Batch b) {
        if (!(b instanceof Editable)) throw new IllegalArgumentException("Архивные партии загружаются из файла");
        List<String> errors = validateBatch(b);
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));
        if (store.get(b.getArticle()) != null) {
            throw new Conflict(b.getArticle());
        }
        store.put(b.getArticle(), b);
        notifyChanged("добавление " + b.getArticle());
    }

    public synchronized Batch update(Batch b) {
        Batch existing = store.get(b.getArticle());
        if (existing == null) throw new Missing(b.getArticle());
        if (!(existing instanceof Editable)) throw new IllegalStateException("Партия read-only");
        if (!(b instanceof Editable e)) throw new IllegalStateException("Должен быть Editable");
        List<String> errors = e.validate();
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));

        Batch updated = b;
        if (b instanceof ImportedBatch imported) {
            // партию изменили - запоминаем когда (поле changeDate, добавленное в версии 2)
            updated = imported.withChangeDate(LocalDate.now().format(DATE_FORMAT));
        }
        store.put(updated.getArticle(), updated);
        notifyChanged("изменение " + updated.getArticle());
        return updated;
    }

    public synchronized void delete(int article) {
        if (store.get(article) == null) throw new Missing(article);
        store.remove(article);
        notifyChanged("удаление " + article);
    }

    public synchronized Batch find(int article) { return store.get(article); }

    /** Все партии списком. Обходим ячейки напрямую, чтобы не портить статистику проб. */
    public synchronized List<Batch> findAll() {
        return store.values();
    }

    public List<String> validateBatch(Batch b) {
        if (b instanceof com.warehouse.model.Editable e) {
            return e.validate();
        }
        if (b instanceof com.warehouse.model.ArchivedBatch ab) {
            return ab.validate();
        }
        return List.of();
    }

    public synchronized HashTable<Integer, Batch> getTable() { return store; }
}
