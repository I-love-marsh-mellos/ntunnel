package com.ilmm.tunnel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

class Shutdown {
    private final List<String> states = new ArrayList<>();
    private final List<AutoCloseable> resources = new CopyOnWriteArrayList<>();
    private final List<Thread> threads = new CopyOnWriteArrayList<>();
    private volatile boolean done = false;

    void register(AutoCloseable r) {
        resources.add(r);
    }

    Thread start(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        threads.add(t);
        t.start();
        return t;
    }

    void shutdown() {
        if (done) return;
        done = true;
        threads.forEach(Thread::interrupt);
        resources.forEach(r -> {
            try {
                r.close();
            } catch (
                    Exception ignored) {
            }
        });
    }

    boolean isShutdown() {
        return done;
    }

    boolean isRunning() {
        return !done;
    }

    void setState(String k, boolean v) {
        if (v) {
            states.add(k);
        } else {
            states.remove(k);
        }
    }

    boolean getState(String k) {
        return states.contains(k);
    }
}