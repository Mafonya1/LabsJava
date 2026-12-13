package com.warehouse.ui.task;

import com.warehouse.io.CsvLoader;
import com.warehouse.io.LoadResult;
import javafx.concurrent.Task;

import java.nio.file.Path;

/**
 * Загрузка CSV в фоновом потоке, чтобы окно не зависало.
 * Парсинг делегируется CsvLoader, чтобы не дублировать логику версий/заголовков.
 */
public class LoadTask extends Task<LoadResult> {

    private final Path file;

    public LoadTask(Path file) {
        this.file = file;
    }

    @Override
    protected LoadResult call() {
        LoadResult result = new CsvLoader().load(file);
        updateProgress(1, 1);
        return result;
    }
}