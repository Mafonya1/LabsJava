package com.warehouse.ui.task;

import com.warehouse.io.serialization.LoadedTable;
import com.warehouse.io.serialization.Serializer;
import javafx.concurrent.Task;

import java.nio.file.Path;

/** Фоновое чтение файла. В сервис данные кладёт контроллер после успешного завершения (и ответа на вопрос о миграции). */
public class ImportTask extends Task<LoadedTable> {

    private final Serializer serializer;
    private final Path file;

    public ImportTask(Serializer serializer, Path file) {
        this.serializer = serializer;
        this.file = file;
    }

    @Override
    protected LoadedTable call() throws Exception {
        if (isCancelled()) {
            return null;
        }
        return serializer.loadWithVersion(file);
    }
}
