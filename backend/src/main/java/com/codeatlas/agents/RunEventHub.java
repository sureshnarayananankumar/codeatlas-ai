package com.codeatlas.agents;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fan-out of live run events to connected SSE clients (single instance; Kafka carries them across instances). */
@Component
public class RunEventHub {

    private final Map<UUID, List<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public void subscribe(UUID runId, SseEmitter emitter) {
        subscribers.computeIfAbsent(runId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        Runnable remove = () -> {
            List<SseEmitter> l = subscribers.get(runId);
            if (l != null) l.remove(emitter);
        };
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
    }

    public void publish(UUID runId, String name, Object payload) {
        List<SseEmitter> l = subscribers.get(runId);
        if (l == null) return;
        for (SseEmitter e : l) {
            try {
                e.send(SseEmitter.event().name(name).data(payload));
            } catch (IOException | IllegalStateException ex) {
                l.remove(e);
            }
        }
    }

    public void complete(UUID runId) {
        List<SseEmitter> l = subscribers.remove(runId);
        if (l == null) return;
        for (SseEmitter e : l) {
            try {
                e.send(SseEmitter.event().name("end").data(Map.of("runId", runId.toString())));
                e.complete();
            } catch (IOException | IllegalStateException ignored) {
                // client already gone
            }
        }
    }
}
