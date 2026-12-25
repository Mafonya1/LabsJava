package com.warehouse.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.warehouse.client.dto.BatchDto;
import com.warehouse.dto.StoreSnapshotDto;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.time.Duration;

/** Реализация API-клиента на стандартном java.net.http.HttpClient. */
public final class HttpApiClient implements ApiClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final String baseUrl;

    public HttpApiClient() { this(System.getProperty("warehouse.api", "http://localhost:8082/api")); }
    private final Duration timeout;
    public HttpApiClient(String baseUrl) { this(baseUrl, Duration.ofSeconds(20)); }
    public HttpApiClient(String baseUrl, Duration timeout) {
        this.timeout = timeout; this.baseUrl = baseUrl.replaceAll("/$", ""); }

    /** Возвращает действие для закрытия потока событий при выходе из GUI. */
    @Override public Runnable subscribe(Runnable refresh, Runnable offline) {
        var request = HttpRequest.newBuilder(URI.create(baseUrl + "/store/events"))
                .header("Accept", "text/event-stream").GET().build();
        var worker = Thread.ofVirtual().name("warehouse-sse").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    var response = http.send(request, HttpResponse.BodyHandlers.ofLines());
                    try (var lines = response.body()) {
                        if (response.statusCode() == 200) {
                            lines.filter(line -> line.startsWith("data:"))
                                 .forEach(line -> refresh.run());
                        }
                    }
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (IOException | java.io.UncheckedIOException disconnected) {
                    // И обрыв соединения, и обычный конец потока требуют переподключения.
                }
                if (Thread.currentThread().isInterrupted()) return;
                offline.run();
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
        return () -> {
            worker.interrupt();
            http.shutdownNow();
        };
    }

    private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300)
            throw new ApiException(response.statusCode(), extractDetail(response.body()));
        return response;
    }
    private String extractDetail(String body) {
        try {
            var node = mapper.readTree(body);
            if (node == null) return "Пустой ответ сервера";
            if (node.hasNonNull("detail")) return node.get("detail").asText();
            if (node.hasNonNull("message")) return node.get("message").asText();
        } catch (IOException malformed) { return "Сервер вернул ошибку без JSON-описания"; }
        return body == null || body.isBlank() ? "Сервер вернул ошибку" : body;
    }
    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(timeout).header("Accept", "application/json");
    }
    private String json(Object value) throws IOException { return mapper.writeValueAsString(value); }

    @Override public List<BatchDto> findAll() throws IOException, InterruptedException {
        return mapper.readValue(send(request("/batches").GET().build()).body(), new TypeReference<>() {});
    }
    @Override public Optional<BatchDto> findByArticle(int article) throws IOException, InterruptedException {
        try { return Optional.of(mapper.readValue(send(request("/batches/" + article).GET().build()).body(), BatchDto.class)); }
        catch (ApiException e) { if (e.getStatusCode() == 404) return Optional.empty(); throw e; }
    }
    @Override public BatchDto create(BatchDto dto) throws IOException, InterruptedException {
        return mapper.readValue(send(request("/batches").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json(dto))).build()).body(), BatchDto.class);
    }
    @Override public BatchDto update(int article, BatchDto dto) throws IOException, InterruptedException {
        return mapper.readValue(send(request("/batches/" + article).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json(dto))).build()).body(), BatchDto.class);
    }
    @Override public void delete(int article) throws IOException, InterruptedException {
        send(request("/batches/" + article).DELETE().build());
    }
    @Override public void addAll(List<BatchDto> batches) throws IOException, InterruptedException {
        send(request("/batches/bulk").timeout(Duration.ofSeconds(120)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json(batches))).build());
    }
    @Override public byte[] export(String format, int version) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/export?format=" + format + "&version=" + version)).timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<byte[]> r = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() < 200 || r.statusCode() >= 300)
            throw new ApiException(r.statusCode(), extractDetail(new String(r.body(), StandardCharsets.UTF_8)));
        return r.body();
    }
    @Override public List<BatchDto> importFile(byte[] bytes, String filename) throws IOException, InterruptedException {
        String boundary = "----Warehouse" + java.util.UUID.randomUUID();
        String prefix = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename.replace("\"", "") + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        byte[] head = prefix.getBytes(StandardCharsets.UTF_8), tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + bytes.length + tail.length];
        System.arraycopy(head,0,body,0,head.length); System.arraycopy(bytes,0,body,head.length,bytes.length); System.arraycopy(tail,0,body,head.length+bytes.length,tail.length);
        String response = send(request("/import").timeout(Duration.ofSeconds(120)).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build()).body();
        return mapper.readValue(response, new TypeReference<>() {});
    }
    @Override public StoreSnapshotDto snapshot() throws IOException, InterruptedException {
        return mapper.readValue(send(request("/store/snapshot").GET().build()).body(), StoreSnapshotDto.class);
    }
}
