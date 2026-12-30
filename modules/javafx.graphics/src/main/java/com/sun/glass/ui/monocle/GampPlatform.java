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

import com.sun.glass.ui.Screen;
import com.sun.glass.ui.Window;

/**
 * Monocle on a window of gamp's. Monocle puts all of an application's windows
 * into that one, which is its screen.
 */
class GampPlatform extends NativePlatform {

    private final GampEventThread events = new GampEventThread();

    GampPlatform() {
        events.open();
    }

    @Override
    protected InputDeviceRegistry createInputDeviceRegistry() {
        return new GampInputDeviceRegistry(this, events, getRunnableProcessor());
    }

    @Override
    protected NativeCursor createCursor() {
        // For a touchscreen: no pointer, with -Dgamp.pointer=false, or GAMP_POINTER=hidden as for all that uses gamp.
        if (!useCursor || !Boolean.parseBoolean(System.getProperty("gamp.pointer", "true"))
                || "hidden".equals(System.getenv("GAMP_POINTER"))) {
            events.later(() -> GampNative.showCursor(false));
            return logSelectedCursor(new NullCursor());
        }
        return logSelectedCursor(new GampCursor(events));
    }

    @Override
    protected NativeScreen createScreen() {
        return new GampScreen(events);
    }

    @Override
    public synchronized AcceleratedScreen getAcceleratedScreen(int[] attributes) throws GLException {
        if (accScreen == null) {
            accScreen = new GampAcceleratedScreen();
        }
        return accScreen;
    }

    // The stage that the window is, if it is one's.
    private MonocleWindow stage;

    /** The one that has the window, or null. */
    private boolean has(MonocleWindow window) {
        if (stage == null && events.followsStage() && window.getOwner() == null && window.isShown()) stage = window;
        return stage == window;
    }

    @Override
    void windowShown(MonocleWindow window) {
        if (!has(window)) return;
        int width = window.getWidth(), height = window.getHeight();
        String title = window.getTitle();
        if (!title.isEmpty()) events.later(() -> GampNative.setTitle(title));
        if (!window.isResizable()) events.later(() -> GampNative.setState(GampNative.FIXED_SIZE));
        windowSized(window, width, height);
    }

    @Override
    void windowSized(MonocleWindow window, int width, int height) {
        if (!has(window) || width <= 0 || height <= 0) return;
        if (width == events.getScreenWidth() && height == events.getScreenHeight()) {
            window.setPlace(0, 0, width, height);
        } else {
            events.later(() -> GampNative.setSize(width, height));
        }
    }

    @Override
    void windowTitled(MonocleWindow window, String title) {
        if (has(window)) events.later(() -> GampNative.setTitle(title));
    }

    @Override
    boolean windowState(MonocleWindow window, int state) {
        if (!has(window)) return false;
        events.later(() -> GampNative.setState(state));
        return true;
    }

    /** The user, or the desktop, changed the window's size. */
    void resized(int width, int height) {
        int oldWidth = events.getScreenWidth(), oldHeight = events.getScreenHeight();
        if ((width == oldWidth && height == oldHeight && stage == null) || width <= 0 || height <= 0) return;
        events.setScreenSize(width, height);
        Screen.notifySettingsChanged();
        for (Window w : Window.getWindowsClone()) {
            if (!(w instanceof MonocleWindow window)) continue;
            boolean all = window.getX() <= 0 && window.getY() <= 0
                    && window.getWidth() >= oldWidth && window.getHeight() >= oldHeight;
            if (window == stage || all) {
                window.setPlace(0, 0, width, height);
            } else if (window.getOwner() == null) {
                // In the middle still, if it was.
                window.setPlace(Math.max(0, window.getX() + (width - oldWidth) / 2),
                                Math.max(0, window.getY() + (height - oldHeight) / 2), window.getWidth(), window.getHeight());
            }
        }
    }

    @Override
    void shutdown() {
        super.shutdown();
        events.close();
    }
}
