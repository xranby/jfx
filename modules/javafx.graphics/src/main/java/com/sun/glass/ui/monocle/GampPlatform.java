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
        return new GampInputDeviceRegistry(events, getRunnableProcessor());
    }

    @Override
    protected NativeCursor createCursor() {
        return logSelectedCursor(useCursor ? new GampCursor(events) : new NullCursor());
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

    @Override
    void shutdown() {
        super.shutdown();
        events.close();
    }
}
