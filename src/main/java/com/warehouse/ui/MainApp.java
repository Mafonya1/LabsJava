package com.warehouse.ui;

import com.warehouse.api.ServerApp;
import javafx.application.Platform;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class MainApp extends Application {
    private static ConfigurableApplicationContext springContext;

    public static ConfigurableApplicationContext getSpringContext() { return springContext; }

    @Override
    public void init() {
        springContext = new SpringApplicationBuilder(ServerApp.class).run();
    }

    @Override
    public void start(Stage stage) throws Exception {
        FXMLLoader loader = new FXMLLoader(MainApp.class.getResource("/com.warehouse/main.fxml"));
        stage.setScene(new Scene(loader.load()));
        stage.setTitle("Склад");
        stage.show();
    }

    @Override
    public void stop() {
        if (springContext != null) springContext.close();
        Platform.exit();
    }

    public static void main(String[] args) { launch(args); }
}
