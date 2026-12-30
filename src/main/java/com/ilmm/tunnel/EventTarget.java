package com.ilmm.tunnel;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class EventTarget {
    private final List<Consumer<TunnelEvent>> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(Consumer<TunnelEvent> listener) {
        listeners.add(listener);
    }

    public void unsubscribe(Consumer<TunnelEvent> listener) {
        listeners.remove(listener);
    }

    public void emit(TunnelEvent event) {
        for (Consumer<TunnelEvent> l : listeners) {
            try {
                l.accept(event);
            } catch (Exception ignored) {}
        }
    }

    public void log(String msg) {
        emit(new TunnelEvent.LogMessage(msg));
    }

    public void logExtra(String msg) {
        emit(new TunnelEvent.ExtraLogMessage(msg));
    }

    public void error(String ctx, String msg) {
        emit(new TunnelEvent.Error(ctx, msg));
    }
}