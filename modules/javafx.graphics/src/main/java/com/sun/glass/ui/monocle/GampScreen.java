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

import com.sun.glass.ui.Pixels;
import java.nio.Buffer;
import java.nio.ByteBuffer;

/** The inside of gamp's window. */
class GampScreen implements NativeScreen {

    private final GampEventThread window;

    GampScreen(GampEventThread window) {
        this.window = window;
    }

    @Override
    public int getDepth() {
        return 32;
    }

    @Override
    public int getNativeFormat() {
        return Pixels.Format.BYTE_BGRA_PRE;
    }

    @Override
    public int getWidth() {
        return window.getScreenWidth();
    }

    @Override
    public int getHeight() {
        return window.getScreenHeight();
    }

    @Override
    public int getDPI() {
        return Integer.getInteger("gamp.dpi", 96);
    }

    /** Not null, so that there is a screen. */
    @Override
    public long getNativeHandle() {
        return 1L;
    }

    @Override
    public float getScale() {
        return Float.parseFloat(System.getProperty("gamp.scale", "1"));
    }

    @Override
    public void shutdown() {
    }

    // All is drawn by GL: see GampAcceleratedScreen.

    @Override
    public void uploadPixels(Buffer b, int x, int y, int width, int height, float alpha) {
    }

    @Override
    public void swapBuffers() {
    }

    @Override
    public ByteBuffer getScreenCapture() {
        return null;
    }
}
