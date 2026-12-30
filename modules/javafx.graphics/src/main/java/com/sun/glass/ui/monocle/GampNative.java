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

import com.sun.glass.utils.NativeLibLoader;

/**
 * The window and the GL context of gamp (https://jausoft.com/cgit/gamp.git),
 * which has them from SDL2: on a desktop a window, and on a Raspberry Pi
 * without one the whole display.
 */
final class GampNative {

    static {
        NativeLibLoader.loadLibrary("glass_monocle_gamp");
    }

    /** What {@link #waitEvents} writes, FIELDS numbers for each. */
    static final int MOUSE_MOVE = 1, MOUSE_PRESS = 2, MOUSE_RELEASE = 3, WHEEL = 4,
                     KEY_PRESS = 5, KEY_RELEASE = 6, CLOSED = 7, FOCUS = 8,
                     TOUCH_DOWN = 9, TOUCH_MOVE = 10, TOUCH_UP = 11, TYPED = 12, RESIZED = 13, REPAINT = 14;
    static final int FIELDS = 4;

    private GampNative() {}

    /**
     * Makes the window and its GL context, on the thread that is to call
     * waitEvents. size: the width and height asked for, or 0 for the size of the
     * display, and then what it is.
     * @return null, or why it failed
     */
    static native String open(String title, int[] size, boolean fullscreen);
    /** Waits up to that many milliseconds for events. @return how many are in the array */
    static native int waitEvents(int[] events, int milliseconds);
    static native void showCursor(boolean visible);
    static native void setSize(int width, int height);
    static native void setTitle(String title);
    static final int NORMAL = 0, MAXIMIZED = 1, FULLSCREEN = 2, FIXED_SIZE = 3, ANY_SIZE = 4;
    static native void setState(int state);
    static native void close();

    /** For the calling thread, which is the one that renders. */
    static native boolean makeCurrent(boolean current);
    static native boolean swapBuffers();
    static native long glLibrary();
}
