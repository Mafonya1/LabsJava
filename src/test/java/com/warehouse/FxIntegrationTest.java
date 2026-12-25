package com.warehouse;

import java.util.concurrent.*;
import java.net.http.*;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="fx",matches="true")
class FxIntegrationTest {
    TableView<?> table;
    Button refresh;
    Button cancel;
    String url;

    static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(10,TimeUnit.SECONDS);
    }

    void awaitRows(int n) throws Exception {
        for (int i=0; i<150; i++) {
            if (fx(() -> cancel.isDisabled() && table.getItems().size()==n)) return;
            Thread.sleep(100);
        }
        fail("Не дождались строк: "+n);
    }

    int post() throws Exception {
        String body = """
                {"type":"imported","article":210,"name":"Чай","quantity":3,"cell":1,
                 "arrivalDate":"01.02.2026","country":"Китай","customsCode":"CN"}
                """;
        try (var http = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(java.net.URI.create(url+"/batches"))
                    .header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            return http.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    @Test void fxmlAndHttp() throws Exception {
        System.setProperty("server.port","0");
        System.setProperty("server.address","127.0.0.1");
        var app = new com.warehouse.ui.MainApp();
        app.init();
        var context = com.warehouse.ui.MainApp.getSpringContext();
        try {
            url="http://127.0.0.1:"+context.getEnvironment().getProperty("local.server.port")+"/api";
            System.setProperty("warehouse.api",url);
            Platform.startup(() -> Platform.setImplicitExit(false));
            fx(() -> {
                FXMLLoader.load(getClass().getResource("/com.warehouse/batch-dialog.fxml"));
                var loader = new FXMLLoader(getClass().getResource("/com.warehouse/main.fxml"));
                loader.load();
                table = (TableView<?>)loader.getNamespace().get("tableView");
                refresh = (Button)loader.getNamespace().get("btnRefresh");
                cancel = (Button)loader.getNamespace().get("btnCancel");
                assertNotNull(refresh);
                return null;
            });
            awaitRows(3);
            assertEquals(201,post());
            awaitRows(4);
        } finally {
            Platform.exit();
            context.close();
            System.clearProperty("server.port");
            System.clearProperty("server.address");
            System.clearProperty("warehouse.api");
        }
    }
}
