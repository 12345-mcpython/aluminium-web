package com.laosun.web.battle;

import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Every open page, and the one place a snapshot is pushed to all of them.
 */
@Component
public class EventStream implements SmartLifecycle {

    private final List<SseEmitter> clients = new CopyOnWriteArrayList<>();

    private volatile boolean running;

    /**
     * Opens a stream. No timeout: a battle sits still while somebody reads it.
     *
     * @return the emitter
     */
    public SseEmitter open() {
        SseEmitter emitter = new SseEmitter(0L);
        if (!running) {
            emitter.complete();
            return emitter;
        }
        clients.add(emitter);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> clients.remove(emitter));
        emitter.onError(cause -> clients.remove(emitter));
        return emitter;
    }

    /**
     * Pushes one snapshot to everybody watching.
     *
     * @param snapshot what to send
     */
    public void publish(Object snapshot) {
        for (SseEmitter emitter : clients) {
            try {
                emitter.send(SseEmitter.event().name("state").data(snapshot));
            } catch (IOException | IllegalStateException closed) {
                clients.remove(emitter);
            }
        }
    }

    @Override
    public void start() {
        running = true;
    }

    /**
     * Ends every open stream, so a shutdown does not sit waiting on them.
     *
     * <p>An emitter that never times out is an active request, and the web server's graceful shutdown waits for active
     * requests: measured, one open page held a restart for the full 30s phase timeout and then aborted anyway.
     *
     * <p>The phase is above the web server's own, so this runs BEFORE it starts waiting.
     */
    @Override
    public void stop() {
        running = false;
        for (SseEmitter emitter : clients) {
            try {
                emitter.complete();
            } catch (RuntimeException alreadyClosed) {
                // an emitter that ended by itself needs no ending
            }
        }
        clients.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
