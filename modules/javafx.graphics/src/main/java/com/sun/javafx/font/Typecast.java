/*
 * Copyright (c) 2026, 2027, Xerxes Rånby. All rights reserved.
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

package com.sun.javafx.font;

import com.sun.glass.utils.NativeLibLoader;

/** Typecast2, the OpenType library of gamp: what a font has for its glyphs. See Typecast.cpp. */
final class Typecast {

    static {
        NativeLibLoader.loadLibrary("glass_monocle_gamp");
    }

    /** What {@link #points} has for each point. */
    static final int ON_CURVE = 1, END_OF_CONTOUR = 2;

    private Typecast() {}

    /** @return the font, or 0 if it cannot be read */
    static native long open(String file, int index);
    static native void close(long font);
    /** x, y and ON_CURVE | END_OF_CONTOUR of each point, in units of the font with y up; null if there are none */
    static native int[] points(long font, int glyph);
    /** The smallest and the largest x and y: x0, y0, x1, y1 */
    static native int[] bounds(long font, int glyph);
    /** Between two glyphs by the font's table 'kern', which old fonts have */
    static native int kerning(long font, int left, int right);
}
