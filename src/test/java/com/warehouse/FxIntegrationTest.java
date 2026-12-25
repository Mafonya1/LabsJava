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
    com.warehouse.ui.MainController controller;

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
        var context = org.springframework.boot.SpringApplication.run(com.warehouse.api.ServerApp.class);
        try {
            url="http://127.0.0.1:"+context.getEnvironment().getProperty("local.server.port")+"/api";
            System.setProperty("warehouse.api",url);
            Platform.startup(() -> Platform.setImplicitExit(false));
            fx(() -> {
                FXMLLoader.load(getClass().getResource("/com.warehouse/batch-dialog.fxml"));
                var loader = new FXMLLoader(getClass().getResource("/com.warehouse/main.fxml"));
                loader.load();
                controller = loader.getController();
                table = (TableView<?>)loader.getNamespace().get("tableView");
                refresh = (Button)loader.getNamespace().get("btnRefresh");
                cancel = (Button)loader.getNamespace().get("btnCancel");
                assertNotNull(refresh);
                return null;
            });
            awaitRows(0);
            assertEquals(201,post());
            awaitRows(1);
            try (var external = HttpClient.newHttpClient()) {
                var dto = new com.warehouse.client.dto.BatchDto("imported",210,"Чай",15,1,
                        "01.02.2026",null,null,"Китай","CN");
                new com.warehouse.client.HttpApiClient(url).update(210,dto);
                var quantity = (Callable<Integer>) () ->
                        ((com.warehouse.model.Batch)table.getItems().getFirst()).getQuantity();
                for (int i=0; i<100 && fx(quantity)!=15; i++) Thread.sleep(100);
                assertEquals(15, fx(quantity));
                var delete = HttpRequest.newBuilder(java.net.URI.create(url+"/batches/210")).DELETE().build();
                assertEquals(204, external.send(delete, HttpResponse.BodyHandlers.discarding()).statusCode());
            }
            awaitRows(0);
        } finally {
            if (controller != null) fx(() -> { controller.close(); return null; });
            Platform.exit();
            context.close();
            System.clearProperty("server.port");
            System.clearProperty("server.address");
            System.clearProperty("warehouse.api");
        }
    }
}
