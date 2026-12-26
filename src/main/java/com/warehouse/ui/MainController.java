package com.warehouse.ui;

import com.warehouse.client.ApiClient;
import com.warehouse.client.ApiException;
import com.warehouse.client.HttpApiClient;
import com.warehouse.client.dto.BatchDto;
import com.warehouse.dto.StoreSnapshotDto;
import com.warehouse.io.CsvLoader;
import com.warehouse.io.CsvSaver;
import com.warehouse.io.LoadResult;
import com.warehouse.model.*;
import com.warehouse.ui.task.GenerateTask;
import com.warehouse.ui.task.LoadTask;
import javafx.beans.property.SimpleIntegerProperty;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** JavaFX-клиент. Все операции с хранилищем выполняются через ApiClient по HTTP. */
public class MainController implements Initializable {
    private static final int MAX_GENERATE = 200000;
    private final ApiClient api = new HttpApiClient();
    private final ObservableList<Batch> rows = FXCollections.observableArrayList();
    private final HashTableView hashView = new HashTableView();

    @FXML private void handleRefresh() {
        if (activeTask == null) refreshFromServer("ручное обновление");
        else refreshPending = true;
    }
    private boolean refreshPending;
    private boolean closed;
    private Runnable unsubscribe;

    public void close() {
        closed = true;
        if (activeTask != null) activeTask.cancel(true);
        unsubscribe.run();
    }

    @FXML private TableView<Batch> tableView;
    @FXML private TableColumn<Batch,Integer> colArticle, colQuantity, colCell;
    @FXML private TableColumn<Batch,String> colName, colDate, colChangeDate, colNote, colType;
    @FXML private Button btnEdit, btnDelete, btnLoad, btnGenerate, btnCancel, btnImport, btnExport;
    @FXML private TextField tfSearch, tfCount;
    @FXML private ProgressBar progressBar;
    @FXML private Label lblStatus;
    @FXML private ScrollPane visualPane;

    private Task<?> activeTask;

    @Override public void initialize(URL url, ResourceBundle rb) {
        colArticle.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getArticle()).asObject());
        colName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getName()));
        colQuantity.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getQuantity()).asObject());
        colCell.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getCell()).asObject());
        colDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getArrivalDate()));
        colChangeDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getChangeDate()));
        colNote.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNote()));
        colType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue() instanceof ImportedBatch ? "Импортная" : "Архивная"));
        tableView.setItems(rows);
        btnEdit.setDisable(true); btnDelete.setDisable(true); btnCancel.setDisable(true);
        tableView.getSelectionModel().selectedItemProperty().addListener((o,old,b) -> {
            btnDelete.setDisable(b == null); btnEdit.setDisable(!(b instanceof Editable));
        });
        visualPane.setContent(hashView);
        unsubscribe = api.subscribe(
                () -> javafx.application.Platform.runLater(() -> {
                    if (closed) return;
                    if (activeTask == null) refreshFromServer("автообновление SSE");
                    else refreshPending = true;
                }),
                () -> javafx.application.Platform.runLater(() -> {
                    if (!closed) lblStatus.setText("Нет связи с сервером. Повторное подключение через 2 с…");
                }));
        lblStatus.setText("Подключение к серверу…");
    }

    private void runAsync(String message, Callable<?> action, Consumer<Object> success) {
        if (activeTask != null) {
            lblStatus.setText("Дождитесь завершения текущей операции");
            return;
        }
        Task<Object> task = new Task<>() { @Override protected Object call() throws Exception { return action.call(); } };
        activeTask = task;
        lblStatus.setText(message); btnCancel.setDisable(false);
        progressBar.progressProperty().bind(task.progressProperty());
        task.setOnSucceeded(e -> { finishTask(); if (success != null) success.accept(task.getValue()); });
        task.setOnFailed(e -> { Throwable ex = task.getException(); finishTask(); showNetworkError(ex); });
        task.setOnCancelled(e -> { finishTask(); lblStatus.setText("Ожидание отменено. Проверьте результат кнопкой «Обновить»."); });
        Thread thread = new Thread(task, "warehouse-rest-client"); thread.setDaemon(true); thread.start();
    }
    private void finishTask() {
        progressBar.progressProperty().unbind(); progressBar.setProgress(0); btnCancel.setDisable(true); activeTask = null;
        if (refreshPending) {
            refreshPending = false;
            javafx.application.Platform.runLater(() -> {
                if (!closed) handleRefresh();
            });
        }
    }
    private void showNetworkError(Throwable ex) {
        String message = ex == null ? "Неизвестная ошибка" : ex.getMessage();
        if (ex instanceof ApiException apiError) message = "HTTP " + apiError.getStatusCode() + ": " + apiError.getMessage();
        else if (ex instanceof java.net.ConnectException || (message != null && message.contains("Connection refused")))
            message = "Не удалось подключиться к серверу. Запустите ServerApp и проверьте адрес API.";
        else if (ex instanceof java.net.http.HttpTimeoutException)
            message = "Истекло время ожидания ответа сервера.";
        else if (ex instanceof com.fasterxml.jackson.core.JsonProcessingException)
            message = "Ответ сервера не соответствует ожидаемому формату.";
        lblStatus.setText("Ошибка. Проверьте состояние кнопкой «Обновить».");
        error("Ошибка операции", message == null ? "Нет подробностей об ошибке" : message);
    }
    private void refreshFromServer(String operation) {
        if (closed) return;
        runAsync("Получение данных с сервера...", () -> new Object[]{api.findAll().stream().map(BatchDto::toModel).toList(), api.snapshot()}, result -> {
            Object[] data = (Object[]) result;
            @SuppressWarnings("unchecked") List<Batch> batches = (List<Batch>) data[0];
            Batch selected = tableView.getSelectionModel().getSelectedItem();
            rows.setAll(batches);
            tableView.sort();
            if (selected != null) {
                rows.stream().filter(b -> b.getArticle() == selected.getArticle())
                        .findFirst().ifPresent(tableView.getSelectionModel()::select);
            }
            hashView.draw((StoreSnapshotDto)data[1], operation);
            lblStatus.setText("Подключено. Записей: " + rows.size());
        });
    }

    @FXML private void handleAdd() {
        Batch b = showDialog(null); if (b == null) return;
        runAsync("Добавление через REST...", () -> api.create(BatchDto.from(b)), r -> refreshFromServer("POST /batches"));
    }
    @FXML private void handleEdit() {
        Batch selected = tableView.getSelectionModel().getSelectedItem();
        if (!(selected instanceof Editable)) { error("Редактирование", "Архивная партия не редактируется"); return; }
        Batch changed = showDialog(selected); if (changed == null) return;
        runAsync("Изменение через REST...", () -> api.update(changed.getArticle(), BatchDto.from(changed)), r -> refreshFromServer("PUT /batches/{article}"));
    }
    @FXML private void handleDelete() {
        Batch selected = tableView.getSelectionModel().getSelectedItem(); if (selected == null) return;
        runAsync("Удаление через REST...", () -> { api.delete(selected.getArticle()); return null; }, r -> refreshFromServer("DELETE /batches/{article}"));
    }
    private record SearchResult(Optional<BatchDto> batch, StoreSnapshotDto snapshot) {}

    @FXML private void handleFind() {
        final int article;
        try { article = Integer.parseInt(tfSearch.getText().trim()); }
        catch (NumberFormatException e) { error("Поиск", "Артикул должен быть целым числом"); return; }
        runAsync("Поиск на сервере...", () -> {
            var found = api.findByArticle(article);
            return new SearchResult(found, api.snapshot());
        }, result -> {
            SearchResult answer = (SearchResult) result;
            hashView.draw(answer.snapshot(), "GET /batches/" + article);
            rows.removeIf(row -> row.getArticle() == article);
            tableView.getSelectionModel().clearSelection();
            if (answer.batch().isEmpty()) {
                lblStatus.setText("Артикул " + article + " не найден");
                return;
            }
            Batch match = answer.batch().get().toModel();
            rows.add(match);
            tableView.sort();
            tableView.getSelectionModel().select(match);
            tableView.scrollTo(match);
            lblStatus.setText("Найдено: " + match.getName());
        });
    }
    @FXML private void handleSave() {
        FileChooser fc = new FileChooser(); fc.setTitle("Сохранить CSV");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File file = fc.showSaveDialog(window()); if (file == null) return;
        int version = askTargetVersion(); if (version < 0) return;
        runAsync("Сохранение CSV...", () -> {
            new CsvSaver().save(api.findAll().stream().map(BatchDto::toModel).toList(), file.toPath(), version);
            return null;
        }, r -> lblStatus.setText("CSV сохранён: " + file.getName()));
    }
    @FXML private void handleLoad() {
        FileChooser fc = new FileChooser(); fc.setTitle("Загрузить CSV");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File file = fc.showOpenDialog(window()); if (file == null) return;
        runAsync("Чтение CSV и отправка на сервер...", () -> {
            LoadResult loaded = new CsvLoader().load(file.toPath());
            List<BatchDto> accepted = loaded.loaded().stream().filter(MainController::isValidBatch)
                    .map(BatchDto::from).toList();
            if (accepted.size() != loaded.loaded().size())
                throw new IllegalArgumentException("CSV содержит невалидные партии. Загрузка отменена.");
            api.addAll(accepted);
            return new Object[]{accepted.size(), loaded.errors()};
        }, r -> {
            Object[] a=(Object[])r;
            List<?> errors = (List<?>) a[1];
            lblStatus.setText("Передано на сервер: " + a[0] + ", ошибок CSV: " + errors.size());
            if (!errors.isEmpty()) error("Ошибки CSV", errors.stream().map(Object::toString).collect(Collectors.joining("\n")));
            refreshFromServer("импорт CSV через REST");
        });
    }
    @FXML private void handleGenerate() {
        int count;
        try { count = Integer.parseInt(tfCount.getText().trim()); }
        catch (NumberFormatException e) { error("Генерация", "Введите целое число записей"); return; }
        if (count <= 0 || count > MAX_GENERATE) { error("Генерация", "Число записей должно быть от 1 до " + MAX_GENERATE); return; }
        runAsync("Генерация и передача на сервер...", () -> {
            List<BatchDto> generated = new GenerateTask(count, api.findAll().stream().map(BatchDto::toModel).toList()).callForClient();
            api.addAll(generated); return generated.size();
        }, r -> { lblStatus.setText("Сгенерировано и передано: " + r); refreshFromServer("POST /batches/bulk"); });
    }
    @FXML private void handleExport() {
        FileChooser fc = new FileChooser(); fc.setTitle("Экспорт с сервера");
        fc.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("JSON", "*.json"), new FileChooser.ExtensionFilter("Binary", "*.bin"));
        File file = fc.showSaveDialog(window()); if (file == null) return;
        String format = file.getName().toLowerCase().endsWith(".bin") ? "bin" : "json";
        int version = askTargetVersion(); if (version < 0) return;
        runAsync("Экспорт с сервера...", () -> { byte[] bytes=api.export(format, version); Files.write(file.toPath(), bytes); return bytes.length; }, r -> lblStatus.setText("Получен экспорт с сервера: " + file.getName() + " (v" + version + ", " + r + " байт)"));
    }
    @FXML private void handleImport() {
        FileChooser fc = new FileChooser(); fc.setTitle("Импорт на сервер");
        fc.getExtensionFilters().addAll(new FileChooser.ExtensionFilter("JSON/BIN", "*.json", "*.bin"));
        File file = fc.showOpenDialog(window()); if (file == null) return;
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Заменить все данные сервера? Старые версии будут преобразованы в v3.", ButtonType.YES, ButtonType.NO);
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        runAsync("Передача файла серверу...", () -> api.importFile(Files.readAllBytes(file.toPath()), file.getName()), r -> {
            lblStatus.setText("Сервер импортировал записей: " + ((List<?>)r).size()); refreshFromServer("POST /import");
        });
    }
    @FXML private void handleCancel() { if (activeTask != null) activeTask.cancel(true); }

    private int askTargetVersion() {
        List<Integer> versions = java.util.stream.IntStream.rangeClosed(1, Batch.CURRENT_VERSION).boxed().toList();
        ChoiceDialog<Integer> dialog = new ChoiceDialog<>(Batch.CURRENT_VERSION, versions);
        dialog.setTitle("Версия формата"); dialog.setHeaderText("Выберите версию схемы для сохранения");
        dialog.setContentText("v1 — без даты изменения и заметки; v2 — без заметки; v3 — актуальная:");
        Optional<Integer> chosen = dialog.showAndWait();
        if (chosen.isEmpty()) return -1;
        int version = chosen.get();
        if (version < Batch.CURRENT_VERSION) {
            Alert warning = new Alert(Alert.AlertType.CONFIRMATION,
                    "При сохранении в v" + version + " часть полей будет потеряна. Продолжить?",
                    ButtonType.YES, ButtonType.NO);
            warning.setHeaderText("Сохранение в старую версию");
            Optional<ButtonType> answer = warning.showAndWait();
            if (answer.isEmpty() || answer.get() != ButtonType.YES) return -1;
        }
        return version;
    }

    private static boolean isValidBatch(Batch batch) {
        if (batch instanceof Editable editable) return editable.validate().isEmpty();
        if (batch instanceof ArchivedBatch archived) return archived.validate().isEmpty();
        return false;
    }

    private Batch showDialog(Batch existing) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com.warehouse/batch-dialog.fxml"));
            Stage dialog = new Stage(); dialog.initModality(Modality.WINDOW_MODAL); dialog.initOwner(window());
            dialog.setScene(new Scene(loader.load())); BatchDialogController controller=loader.getController();
            controller.setExisting(existing); dialog.showAndWait(); return controller.getResult();
        } catch (IOException e) { error("Диалог", e.getMessage()); return null; }
    }
    private void error(String title, String message) {
        Alert a = new Alert(Alert.AlertType.ERROR, message == null ? "Неизвестная ошибка" : message, ButtonType.OK);
        a.setHeaderText(title); a.showAndWait();
    }
    private Stage window() { return (Stage)tableView.getScene().getWindow(); }
}
