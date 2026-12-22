package com.warehouse.ui;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Отдельное клиентское JavaFX-приложение. Сервер здесь не запускается. */
public class MainApp extends Application {
    @Override public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(MainApp.class.getResource("/com.warehouse/main.fxml"));
        stage.setScene(new Scene(loader.load()));
        stage.setTitle("Склад — REST-клиент");
        stage.show();
    }
    public static void main(String[] args) { launch(args); }
}
