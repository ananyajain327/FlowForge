package com.flowforge.notification.service;

import com.flowforge.notification.dto.NotificationResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages per-user Server-Sent Events (SSE) streams for real-time in-app notifications.
 */
@Slf4j
@Service
public class NotificationSseService {

    private static final long EMITTER_TIMEOUT_MS = 1_800_000L; // 30 minutes

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emittersByUser = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = emittersByUser.computeIfAbsent(userId, ignored -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> removeEmitter(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                .name("connected")
                .data(Map.of("status", "connected", "timestamp", Instant.now().toString())));
        } catch (IOException ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void sendNotification(UUID userId, NotificationResponse notification) {
        if (userId == null || notification == null) {
            return;
        }
        List<SseEmitter> emitters = emittersByUser.get(userId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                    .id(notification.id().toString())
                    .name("notification")
                    .data(notification));
            } catch (Exception ex) {
                log.debug("Removing closed SSE emitter for user={}", userId);
                removeEmitter(userId, emitter);
            }
        }
    }

    @Scheduled(fixedDelay = 25000)
    public void sendHeartbeat() {
        if (emittersByUser.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, CopyOnWriteArrayList<SseEmitter>> entry : emittersByUser.entrySet()) {
            UUID userId = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event().name("ping").data("keepalive"));
                } catch (Exception ex) {
                    removeEmitter(userId, emitter);
                }
            }
        }
    }

    public int activeConnectionCount(UUID userId) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByUser.get(userId);
        return list != null ? list.size() : 0;
    }

    private void removeEmitter(UUID userId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByUser.get(userId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersByUser.remove(userId, list);
            }
        }
    }
}
