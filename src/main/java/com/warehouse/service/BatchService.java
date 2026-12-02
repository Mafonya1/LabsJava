package com.warehouse.service;

import com.warehouse.io.CsvLoader;
import com.warehouse.io.CsvSaver;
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

    // Хранилище - наша хеш-таблица Ключ - артикул.
    private HashTable<Integer, Batch> store = new HashTable<>();
    private final CsvLoader loader = new CsvLoader();
    private final CsvSaver saver = new CsvSaver();

    public HashTable<Integer, Batch> getStorage() {
        return store;
    }

    //Заменяет текущую таблицу на загруженную из файла
    public void setStorage(HashTable<Integer, Batch> loadedStorage) {
        this.store = (loadedStorage != null) ? loadedStorage : new HashTable<>();
    }

    public LoadResult load(Path file) {
        LoadResult result = loader.load(file);
        addAll(result.loaded());
        return result;
    }

    /** Кладёт в таблицу пачку партий (из файла или сгенерированных). */
    public void addAll(List<Batch> batches) {
        for (Batch b : batches) {
            store.put(b.getArticle(), b);
        }
    }

    public void save(Path file) throws IOException {
        saver.save(findAll(), file);
    }

    public void add(Batch b) {
        if (!(b instanceof Editable e)) {
            throw new IllegalArgumentException("Добавлять можно только редактируемые типы");
        } 
        List<String> errors = e.validate();
        if (!errors.isEmpty()) throw new IllegalArgumentException(String.join("; ", errors));
        // put заменил бы существующую партию (даже архивную), поэтому сначала проверяем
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

    public HashTable<Integer, Batch> getTable() { return store; }
}
