package com.warehouse.ui;

import com.warehouse.io.LoadError;
import com.warehouse.io.LoadResult;
import com.warehouse.io.serialization.Serializer;
import com.warehouse.io.serialization.Serializers;
import com.warehouse.model.ArchivedBatch;
import com.warehouse.model.Batch;
import com.warehouse.model.Editable;
import com.warehouse.model.ImportedBatch;
import com.warehouse.service.BatchService;
import com.warehouse.structure.HashTable;
import com.warehouse.ui.task.ExportTask;
import com.warehouse.ui.task.GenerateTask;
import com.warehouse.ui.task.ImportTask;
import com.warehouse.ui.task.LoadTask;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class MainController implements Initializable {

    private static final int MAX_GENERATE = 200000;

    @FXML private TableView<Batch> tableView;
    @FXML private TableColumn<Batch, Integer> colArticle;
    @FXML private TableColumn<Batch, String> colName;
    @FXML private TableColumn<Batch, Integer> colQuantity;
    @FXML private TableColumn<Batch, Integer> colCell;
    @FXML private TableColumn<Batch, String> colDate;
    @FXML private TableColumn<Batch, String> colType;

    @FXML private Button btnAdd;
    @FXML private Button btnEdit;
    @FXML private Button btnDelete;
    @FXML private Button btnLoad;
    @FXML private Button btnGenerate;
    @FXML private Button btnCancel;
    @FXML private Button btnImport;   // лаб. 3
    @FXML private Button btnExport;

    @FXML private TextField tfSearch;
    @FXML private TextField tfCount;
    @FXML private ProgressBar progressBar;
    @FXML private Label lblStatus;
    @FXML private ScrollPane visualPane;

    private final HashTableView hashView = new HashTableView();
    private final BatchService service = new BatchService();
    private final ObservableList<Batch> rows = FXCollections.observableArrayList();

    // фоновые задачи
    private LoadTask loadTask;
    private GenerateTask generateTask;
    private ExportTask exportTask;
    private ImportTask importTask;


    @Override
    public void initialize(URL url, ResourceBundle rb) {
        colArticle.setCellValueFactory(cd -> new javafx.beans.property.SimpleIntegerProperty(cd.getValue().getArticle()).asObject());
        colName.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getName()));
        colQuantity.setCellValueFactory(cd -> new javafx.beans.property.SimpleIntegerProperty(cd.getValue().getQuantity()).asObject());
        colCell.setCellValueFactory(cd -> new javafx.beans.property.SimpleIntegerProperty(cd.getValue().getCell()).asObject());
        colDate.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getArrivalDate()));
        colType.setCellValueFactory(cd -> {
            Batch b = cd.getValue();
            String t = b instanceof ImportedBatch ? "Импортная"
                    : b instanceof ArchivedBatch ? "Архивная" : "?";
            return new SimpleStringProperty(t);
        });

        tableView.setItems(rows);
        btnEdit.setDisable(true);
        btnDelete.setDisable(true);
        btnCancel.setDisable(true);

        tableView.getSelectionModel().selectedItemProperty().addListener((obs, old, nw) -> {
            boolean sel = nw != null;
            btnDelete.setDisable(!sel);
            btnEdit.setDisable(!(nw instanceof Editable));
        });

        visualPane.setContent(hashView);
        hashView.draw(service.getTable(), "таблица пуста");

        tryLoadDefaultFile();
    }

    private void tryLoadDefaultFile() {
        Path p = Path.of("batches.csv");
        if (java.nio.file.Files.exists(p)) {
            LoadResult r = service.load(p);
            refresh("загрузка batches.csv");
            if (r.hasErrors()) showErrors(r);
        }
    }

    /** Обновляет таблицу на экране и перерисовывает хеш-таблицу */
    private void refresh(String operation) {
        rows.setAll(service.findAll());

        hashView.draw(service.getTable(), operation);
    }

    // ---------- кнопки ----------

    @FXML
    private void handleAdd() {
        Batch b = showDialog(null);
        if (b != null) {
            try {
                service.add(b);
                refresh("put(" + b.getArticle() + ")");
            } catch (Exception e) {
                error("Ошибка добавления", e.getMessage());
            }
        }
    }

    @FXML
    private void handleEdit() {
        Batch sel = tableView.getSelectionModel().getSelectedItem();
        if (!(sel instanceof Editable)) {
            error("Редактирование", "Партия read-only");
            return;
        }
        Batch updated = showDialog(sel);
        if (updated != null) {
            try {
                service.update(updated);
                refresh("put(" + updated.getArticle() + ") - изменение");
            } catch (Exception e) {
                error("Ошибка редактирования", e.getMessage());
            }
        }
    }

    @FXML
    private void handleDelete() {
        Batch sel = tableView.getSelectionModel().getSelectedItem();
        if (sel != null) {
            int article = sel.getArticle();
            service.delete(article);
            refresh("remove(" + article + ")");
        }
    }

    @FXML
    private void handleFind() {
        int article;
        try {
            article = Integer.parseInt(tfSearch.getText().trim());
        } catch (NumberFormatException e) {
            error("Поиск", "Артикул должен быть целым числом");
            return;
        }

        Batch found = service.find(article);
        hashView.draw(service.getTable(), "get(" + article + ")");

        if (found == null) {
            lblStatus.setText("Артикул " + article + " не найден");
            tableView.getSelectionModel().clearSelection();
        } else {
            lblStatus.setText("Найдено: " + found.getName());
            tableView.getSelectionModel().select(found);
            tableView.scrollTo(found);
        }
    }

    @FXML
    private void handleSave() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Сохранить CSV");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File f = fc.showSaveDialog(window());
        if (f != null) {
            try {
                service.save(f.toPath());
            } catch (IOException e) {
                error("Ошибка сохранения", e.getMessage());
            }
        }
    }

    // ---------- фоновые задачи ----------

    @FXML
    private void handleLoad() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Загрузить CSV");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File f = fc.showOpenDialog(window());
        if (f == null) {
            return;
        }

        loadTask = new LoadTask(f.toPath());
        loadTask.setOnSucceeded(e -> loadFinished());     // когда задача закончится - вызвать loadFinished()
        loadTask.setOnFailed(e -> taskFailed(loadTask));
        loadTask.setOnCancelled(e -> taskCancelled());
        startTask(loadTask, "Загрузка файла...");
    }

    @FXML
    private void handleGenerate() {
        int count;
        try {
            count = Integer.parseInt(tfCount.getText().trim());
        } catch (NumberFormatException e) {
            error("Генерация", "Введите целое число записей");
            return;
        }
        if (count <= 0 || count > MAX_GENERATE) {
            error("Генерация", "Число записей должно быть от 1 до " + MAX_GENERATE);
            return;
        }

        generateTask = new GenerateTask(count);
        generateTask.setOnSucceeded(e -> generateFinished());
        generateTask.setOnFailed(e -> taskFailed(generateTask));
        generateTask.setOnCancelled(e -> taskCancelled());
        startTask(generateTask, "Генерация...");
    }


    @FXML
    private void handleExport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Экспорт данных склада");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("JSON файлы (*.json)", "*.json"),
                new FileChooser.ExtensionFilter("Бинарные файлы (*.bin)", "*.bin")
        );

        File selectedFile = chooser.showSaveDialog(window());
        if (selectedFile == null) return;

        Path path = selectedFile.toPath();
        Serializer serializer;

        try {
            serializer = Serializers.forFile(path);
        } catch (IllegalArgumentException e) {
            error("Экспорт", e.getMessage());
            return;
        }

        HashTable<Integer, Batch> snapshot = new HashTable<>();
        for (Batch b : service.findAll()) {
            snapshot.put(b.getArticle(), b);
        }

        exportTask = new ExportTask(serializer, snapshot, path);
        exportTask.setOnSucceeded(e -> exportFinished(path));
        exportTask.setOnFailed(e -> taskFailed(exportTask));
        exportTask.setOnCancelled(e -> taskCancelled());

        startTask(exportTask, "Экспорт...");
    }

    @FXML
    private void handleImport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Импорт данных склада");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Все поддерживаемые (*.json, *.bin)", "*.json", "*.bin"),
                new FileChooser.ExtensionFilter("JSON файлы (*.json)", "*.json"),
                new FileChooser.ExtensionFilter("Бинарные файлы (*.bin)", "*.bin")
        );

        File selectedFile = chooser.showOpenDialog(window());
        if (selectedFile == null) {
            return;
        }

        Path path = selectedFile.toPath();
        Serializer serializer;
        try {
            serializer = Serializers.forFile(path);
        } catch (IllegalArgumentException e) {
            error("Импорт", e.getMessage());
            return;
        }

        importTask = new ImportTask(serializer, path);
        importTask.setOnSucceeded(e -> importFinished(path));
        importTask.setOnFailed(e -> taskFailed(importTask));
        importTask.setOnCancelled(e -> taskCancelled());

        startTask(importTask, "Импорт...");
    }
    @FXML
    private void handleCancel() {
        if (loadTask != null) {
            loadTask.cancel();
        }
        if (generateTask != null) {
            generateTask.cancel();
        }
        if (exportTask != null) {
            exportTask.cancel();
        }
        if (importTask != null) {
            importTask.cancel();
        }
    }

    private void loadFinished() {
        LoadResult result = loadTask.getValue();

        List<Batch> accepted = new ArrayList<>();
        List<LoadError> errors = new ArrayList<>(result.errors());
        for (Batch b : result.loaded()) {
            List<String> problems = service.validateBatch(b);
            if (problems.isEmpty()) accepted.add(b);
            else errors.add(new LoadError(-1, b.toString(), LoadError.ErrorCode.BAD_FIELD, String.join("; ", problems)));
        }

        service.addAll(accepted); // добавляем только валидные
        refresh("загрузка файла");
        endTask("Загружено записей: " + accepted.size());

        if (!errors.isEmpty()) {
            showErrors(new LoadResult(accepted, errors));
        }
    }

    private void generateFinished() {
        List<Batch> generated = generateTask.getValue();
        service.addAll(generated);
        refresh("генерация");
        endTask("Сгенерировано: " + generated.size() + ", в таблице: " + service.getTable().size());
    }

    private void exportFinished(Path path) {
        endTask("Экспортировано в " + path.getFileName());
    }

    private void importFinished(Path path) {
        HashTable<Integer, Batch> loadedTable = importTask.getValue();

        LoadResult validation = service.setStorageValidated(loadedTable);
        if (validation.hasErrors()) {
            showErrors(validation);
            endTask("Импорт отменён: невалидные данные");
            return;
        }

        refresh("импорт " + path.getFileName());
        endTask("Импортировано записей: " + loadedTable.size());
    }

    private void taskFailed(Task<?> task) {
        endTask("Ошибка");
        Throwable ex = task.getException();
        String msg = (ex == null || ex.getMessage() == null) ? "Неизвестная ошибка" : ex.getMessage();
        error("Ошибка", msg);
    }

    private void taskCancelled() {
        endTask("Операция отменена");
    }

    private void startTask(Task<?> task, String text) {
        btnLoad.setDisable(true);
        btnGenerate.setDisable(true);
        btnExport.setDisable(true);
        btnImport.setDisable(true);
        btnCancel.setDisable(false);
        lblStatus.setText(text);
        progressBar.progressProperty().bind(task.progressProperty()); // полоска следует за задачей
        progressBar.progressProperty().bind(task.progressProperty()); // полоска следует за задачей

        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
    }

    private void endTask(String text) {
        progressBar.progressProperty().unbind();
        progressBar.setProgress(0);
        lblStatus.setText(text);
        btnLoad.setDisable(false);
        btnGenerate.setDisable(false);
        btnExport.setDisable(false);
        btnImport.setDisable(false);
        btnCancel.setDisable(true);
        loadTask = null;
        generateTask = null;
        exportTask = null;
        importTask = null;
    }

    // ---------- вспомогательное ----------

    private Batch showDialog(Batch existing) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com.warehouse/batch-dialog.fxml"));
            Stage dialog = new Stage();
            dialog.initModality(Modality.WINDOW_MODAL);
            dialog.initOwner(window());
            dialog.setScene(new Scene(loader.load()));
            BatchDialogController ctrl = loader.getController();
            ctrl.setExisting(existing);
            dialog.showAndWait();
            return ctrl.getResult();
        } catch (IOException e) {
            error("Диалог", e.getMessage());
            return null;
        }
    }

    private void showErrors(LoadResult r) {
        StringBuilder sb = new StringBuilder("Пропущено строк: " + r.errors().size() + "\n");
        for (LoadError e : r.errors()) {
            sb.append("Строка ").append(e.lineNumber())
                    .append(" [").append(e.code()).append("]: ")
                    .append(e.message()).append("\n");
        }
        Alert a = new Alert(Alert.AlertType.WARNING, sb.toString(), ButtonType.OK);
        a.setHeaderText("Ошибки загрузки данных");
        a.showAndWait();
    }

    private void error(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR, msg, ButtonType.OK);
        a.setHeaderText(title);
        a.showAndWait();
    }

    private Stage window() {
        return (Stage) tableView.getScene().getWindow();
    }
}
