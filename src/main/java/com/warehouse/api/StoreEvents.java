package com.warehouse.api;

import com.warehouse.service.BatchService;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

@RestController
public class StoreEvents {
    private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final Consumer<String> listener = operation -> dirty.set(true);
    private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor();
    private final BatchService service;
    private long nextHeartbeat = System.nanoTime();

    public StoreEvents(BatchService service) {
        this.service = service;
        service.addChangeListener(listener);
        // Сетевой ввод-вывод выполняется вне блокировки BatchService.
        sender.scheduleWithFixedDelay(this::publish, 150, 150, TimeUnit.MILLISECONDS);
    }

    @GetMapping(value="/api/store/events", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe() throws IOException {
        var client = new SseEmitter(0L);
        client.onCompletion(() -> clients.remove(client));
        client.onTimeout(() -> clients.remove(client));
        client.onError(error -> clients.remove(client));
        clients.add(client);
        // После разрыва клиент перечитает и пропущенные изменения.
        try {
            client.send(SseEmitter.event().data("ready"));
        } catch (IOException | IllegalStateException ex) {
            clients.remove(client);
            throw ex;
        }
        return client;
    }

    private void publish() {
        boolean changed = dirty.getAndSet(false);
        if (!changed && System.nanoTime() - nextHeartbeat < 0) return;
        nextHeartbeat = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (var client : clients) {
            try {
                client.send(changed ? SseEmitter.event().data("changed")
                                    : SseEmitter.event().comment("keepalive"));
            } catch (IOException | IllegalStateException disconnected) {
                clients.remove(client);
            }
        }
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        service.removeChangeListener(listener);
        sender.shutdownNow();
        clients.forEach(SseEmitter::complete);
        clients.clear();
    }
}
