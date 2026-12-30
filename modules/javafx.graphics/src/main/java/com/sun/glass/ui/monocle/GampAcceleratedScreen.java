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

/** The GL context of gamp's window, for Prism's ES2 pipeline. */
class GampAcceleratedScreen extends AcceleratedScreen {

    @Override
    public void enableRendering(boolean flag) {
        GampNative.makeCurrent(flag);
    }

    @Override
    public long getGLHandle() {
        return GampNative.glLibrary();
    }

    @Override
    public boolean swapBuffers() {
        synchronized (NativeScreen.framebufferSwapLock) {
            return GampNative.swapBuffers();
        }
    }
}
