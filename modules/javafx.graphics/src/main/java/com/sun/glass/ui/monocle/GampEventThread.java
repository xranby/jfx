/*
 * Copyright (c) 2026, Xerxes Rånby. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.  Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 */

package com.sun.glass.ui.monocle;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The thread that has gamp's window: it makes it, and gets its events.
 *
 * -Dgamp.geometry=WIDTHxHEIGHT is the size of the window, and
 * -Dgamp.fullscreen=true lets it cover the display. Without a desktop it
 * always does.
 *
 * On a desktop and without a geometry the window belongs to the application's first stage: it has
 * its size and title, and the stage has the window's when the user changes that.
 */
class GampEventThread extends Thread {

    interface Listener {
        void event(int type, int a, int b, int c);
    }

    private final CountDownLatch opened = new CountDownLatch(1), closed = new CountDownLatch(1);
    private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final int[] size = {0, 0};
    private volatile Listener listener;
    private volatile boolean closing;
    private boolean follows;
    private volatile String failure;

    GampEventThread() {
        super("Gamp Events");
        setDaemon(true);
    }

    void open() {
        start();
        try {
            opened.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (failure != null) {
            throw new UnsupportedOperationException("No window of gamp's: " + failure);
        }
    }

    void close() {
        closing = true;
        try {
            closed.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    int getScreenWidth() {
        return size[0];
    }

    int getScreenHeight() {
        return size[1];
    }

    void setScreenSize(int width, int height) {
        size[0] = width;
        size[1] = height;
    }

    /** Whether the window is the first stage's. */
    boolean followsStage() {
        return follows;
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Runs it on this thread, soon. */
    void later(Runnable task) {
        tasks.add(task);
    }

    @Override
    public void run() {
        boolean desktop = System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null;
        // That of a browser may have its whole display only when somebody asks for it; the window is as large as the page.
        boolean page = System.getProperty("os.arch", "").startsWith("wasm");
        String geometry = System.getProperty("gamp.geometry", desktop ? "1280x720" : "");
        follows = desktop && System.getProperty("gamp.geometry") == null && !Boolean.getBoolean("gamp.fullscreen");
        try {
            if (!geometry.isEmpty()) {
                String[] parts = geometry.split("x");
                size[0] = Integer.parseInt(parts[0]);
                size[1] = Integer.parseInt(parts[1]);
            }
            failure = GampNative.open(System.getProperty("gamp.title", "JavaFX"), size,
                    Boolean.getBoolean("gamp.fullscreen") || !desktop && !page);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            failure = "gamp.geometry is to be WIDTHxHEIGHT, not " + geometry;
        } catch (Throwable t) {
            failure = t.toString();
        }
        opened.countDown();
        if (failure != null) {
            return;
        }
        int[] events = new int[64 * GampNative.FIELDS];
        while (!closing) {
            for (Runnable task; (task = tasks.poll()) != null; ) {
                task.run();
            }
            int count = GampNative.waitEvents(events, 20);
            Listener l = listener;
            for (int i = 0; i < count && l != null; i++) {
                int at = i * GampNative.FIELDS;
                l.event(events[at], events[at + 1], events[at + 2], events[at + 3]);
            }
        }
        GampNative.close();
        closed.countDown();
    }
}
