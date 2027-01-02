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

import com.sun.javafx.geom.Path2D;
import com.sun.javafx.geom.PathIterator;
import com.sun.javafx.geom.RectBounds;
import com.sun.javafx.geom.Shape;

final class TypecastGlyph implements Glyph {
    private static final int ROWS = 4, PARTS = 16;
    private final TypecastStrike strike;
    private final int code;
    private byte[] pixels;
    private int left, top, width, height;

    TypecastGlyph(TypecastStrike strike, int code) {
        this.strike = strike;
        this.code = code;
    }

    /** How much of each pixel it covers, as gamp's curves are not drawn if the outline crosses itself */
    private void draw() {
        if (pixels != null) {
            return;
        }
        Path2D path = strike.outline(code);
        path.transform(strike.getTransform());
        RectBounds b = (RectBounds) path.getBounds();
        left = (int) Math.floor(b.getMinX());
        top = (int) Math.floor(b.getMinY());
        width = b.isEmpty() ? 0 : (int) Math.ceil(b.getMaxX()) - left;
        height = b.isEmpty() ? 0 : (int) Math.ceil(b.getMaxY()) - top;
        pixels = new byte[width * height];
        if (width == 0 || height == 0) {
            return;
        }
        int[] turn = new int[(width * PARTS + 1) * height * ROWS];
        float[] c = new float[6];
        float mx = 0, my = 0, x = 0, y = 0;
        for (PathIterator it = path.getPathIterator(null, .1f); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> { mx = x = c[0]; my = y = c[1]; }
                case PathIterator.SEG_LINETO -> { line(turn, x, y, c[0], c[1]); x = c[0]; y = c[1]; }
                default -> { line(turn, x, y, mx, my); x = mx; y = my; }
            }
        }
        for (int row = 0; row < height * ROWS; row++) {
            int from = row * (width * PARTS + 1), wind = 0;
            for (int i = 0; i < width * PARTS; i++) {
                wind += turn[from + i];
                turn[from + i] = wind != 0 ? 1 : 0;
            }
        }
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                int sum = 0;
                for (int r = 0; r < ROWS; r++) {
                    for (int i = 0, at = (py * ROWS + r) * (width * PARTS + 1) + px * PARTS; i < PARTS; i++) {
                        sum += turn[at + i];
                    }
                }
                pixels[py * width + px] = (byte) (sum * 255 / (ROWS * PARTS));
            }
        }
    }

    private void line(int[] turn, float x0, float y0, float x1, float y1) {
        if (y0 == y1) {
            return;
        }
        int way = y0 < y1 ? 1 : -1;
        float a = (Math.min(y0, y1) - top) * ROWS, b = (Math.max(y0, y1) - top) * ROWS, slope = (x1 - x0) / (y1 - y0);
        for (int row = Math.max(0, (int) Math.ceil(a - .5f)); row < Math.min(height * ROWS, Math.ceil(b - .5f)); row++) {
            float x = x0 + ((row + .5f) / ROWS + top - y0) * slope;
            int at = Math.max(0, Math.min(width * PARTS, Math.round((x - left) * PARTS)));
            turn[row * (width * PARTS + 1) + at] += way;
        }
    }

    @Override public int getGlyphCode() { return code; }
    @Override public RectBounds getBBox() { float[] b = strike.getFontResource().getGlyphBoundingBox(code, strike.getSize(), new float[4]); return new RectBounds(b[0], b[1], b[2], b[3]); }
    @Override public float getAdvance() { return strike.getFontResource().getAdvance(code, strike.getSize()); }
    @Override public Shape getShape() { return strike.outline(code); }
    @Override public byte[] getPixelData() { draw(); return pixels; }
    @Override public byte[] getPixelData(int subPixel) { return getPixelData(); }
    @Override public float getPixelXAdvance() { return (float) (getAdvance() * strike.getTransform().getMxx()); }
    @Override public float getPixelYAdvance() { return (float) (getAdvance() * strike.getTransform().getMyx()); }
    @Override public int getWidth() { draw(); return width; }
    @Override public int getHeight() { draw(); return height; }
    @Override public int getOriginX() { draw(); return left; }
    @Override public int getOriginY() { draw(); return top; }
    @Override public boolean isLCDGlyph() { return false; }
}
