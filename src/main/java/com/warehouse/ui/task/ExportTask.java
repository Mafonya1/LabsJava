package com.warehouse.ui.task;

import com.warehouse.io.serialization.Serializer;
import com.warehouse.model.Batch;
import com.warehouse.structure.HashTable;
import javafx.concurrent.Task;

import java.nio.file.Path;

public class ExportTask extends Task<Void>{
    private final Serializer serializer;
    private final HashTable<Integer, Batch> snapshot;
    private final Path file;
    private final int targetVersion;   // версия схемы, в которую сохраняем (обратная совместимость)

    public ExportTask(Serializer serializer, HashTable<Integer, Batch> snapshot, Path file, int targetVersion) {
        this.serializer = serializer;
        this.snapshot = snapshot;
        this.file = file;
        this.targetVersion = targetVersion;
    }

    @Override
    protected Void call() throws Exception {
        if (isCancelled()) {
            return null;                 // пользователь нажал "Отмена"
        }
        serializer.save(snapshot, file, targetVersion);
        return null;
    }
}
