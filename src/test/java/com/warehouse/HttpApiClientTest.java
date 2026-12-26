package com.warehouse;

import com.warehouse.api.ServerApp;
import com.warehouse.client.*;
import com.warehouse.client.dto.BatchDto;
import com.warehouse.service.BatchService;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes=ServerApp.class, webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class HttpApiClientTest {
    @LocalServerPort int port;
    @org.springframework.beans.factory.annotation.Autowired BatchService service;
    ApiClient api;
    BatchDto sample = new BatchDto("imported",21,"Лён",3,4,"12.10.2026",null,null,"Китай","CN");

    @BeforeEach void setup() {
        service.setStorage(null);
        api = new HttpApiClient("http://127.0.0.1:"+port+"/api");
    }

    @Test void crud() throws Exception {
        assertEquals("Лён", api.create(sample).name());
        assertEquals("imported", api.findAll().getFirst().type());
        assertNotEquals("Не изменялась", api.update(21,sample).changeDate());
        api.delete(21);
        assertTrue(api.findByArticle(21).isEmpty());
        assertEquals(1, api.snapshot().deletedCount());
    }

    @Test void atomicBulk() throws Exception {
        assertEquals(409,assertThrows(ApiException.class,()->api.addAll(List.of(sample,sample))).getStatusCode());
        assertTrue(api.findAll().isEmpty());
    }

    @Test void archived() throws Exception {
        api.addAll(List.of(new BatchDto("archived",21,"Архив",1,1,"01.02.2026",null,null,null,null)));
        assertEquals(422,assertThrows(ApiException.class,()->api.update(21,sample)).getStatusCode());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"json","bin"})
    void files(String format) throws Exception {
        api.create(sample);
        for (int v=1; v<=3; v++) {
            byte[] data = api.export(format,v);
            api.delete(21);
            var restored = api.importFile(data,"склад."+format).getFirst();
            assertEquals("Лён", restored.name());
            assertTrue(restored.toModel() instanceof com.warehouse.model.Editable);
        }
    }

    @Test void invalidFile() throws Exception {
        api.create(sample);
        assertEquals(400,assertThrows(ApiException.class,()->api.importFile(new byte[]{1,2},"x.bin")).getStatusCode());
        assertEquals(1,api.snapshot().size());
    }

    @Test void unavailable() throws Exception {
        int closed;
        try (var socket = new java.net.ServerSocket(0)) { closed = socket.getLocalPort(); }
        var client = new HttpApiClient("http://127.0.0.1:"+closed);
        assertThrows(java.net.ConnectException.class,client::findAll);
    }

    @Test void timeout() throws Exception {
        try (var silent = new java.net.ServerSocket(0)) {
            var client = new HttpApiClient("http://127.0.0.1:"+silent.getLocalPort(),java.time.Duration.ofMillis(300));
            assertThrows(java.net.http.HttpTimeoutException.class,client::findAll);
        }
    }

    @Test void reconnectAfterStreamEnds() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/store/events", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type","text/event-stream");
                exchange.sendResponseHeaders(200,0);
                exchange.getResponseBody().write("data:ready\n\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        });
        server.start();
        var client = new HttpApiClient("http://127.0.0.1:"+server.getAddress().getPort()+"/api");
        var ready = new java.util.concurrent.CountDownLatch(2);
        var offline = new java.util.concurrent.CountDownLatch(1);
        var close = client.subscribe(ready::countDown, offline::countDown);
        try {
            assertTrue(offline.await(5,java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(ready.await(6,java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            close.run();
            server.stop(0);
        }
    }
}
