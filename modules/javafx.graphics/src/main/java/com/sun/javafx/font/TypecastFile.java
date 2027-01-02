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
import com.sun.javafx.geom.transform.BaseTransform;
import java.util.HashMap;

/** A font with TrueType's outlines, which Typecast2 reads */
final class TypecastFile extends PrismFontFile {

    private static final int[] NOTHING = new int[4];

    /** Typecast2's, which is made when the first glyph is asked for, as OpenJFX looks at many fonts for their names only */
    private long font;
    private boolean opened;
    private final HashMap<Integer, Path2D> outlines = new HashMap<>();

    TypecastFile(String name, String filename, int index, boolean register, boolean embedded, boolean copy) throws Exception {
        super(name, filename, index, register, embedded, copy);
    }

    boolean hasOutlines() {
        return !isCFF() && getDirectoryEntry(OpenTypeLayout.tag("glyf")) != null;
    }

    private synchronized long font() {
        if (!opened) {
            opened = true;
            font = hasOutlines() ? Typecast.open(getFileName(), getFontIndex()) : 0;
            if (font != 0) {
                long it = font;
                Disposer.addRecord(this, () -> Typecast.close(it));
            }
            if (PrismFontFactory.debugFonts) {
                System.err.println("Typecast2 " + (font != 0 ? "reads " : "cannot read ") + getFileName());
            }
        }
        return font;
    }

    int kerning(int a, int b) {
        long font = font();
        return font == 0 ? 0 : Typecast.kerning(font, a, b);
    }

    @Override
    protected PrismFontStrike<?> createStrike(float size, BaseTransform transform, int mode, FontStrikeDesc desc) {
        return new TypecastStrike(this, size, transform, mode, desc);
    }

    @Override
    protected int[] createGlyphBoundingBox(int glyph) {
        long font = font();
        return font == 0 ? NOTHING : Typecast.bounds(font, glyph);
    }

    Path2D createGlyphOutline(int glyph, float size) {
        float s = size / getUnitsPerEm();
        Path2D path = new Path2D(outline(glyph));
        path.transform(BaseTransform.getScaleInstance(s, -s));
        return path;
    }

    /** In units of the font, and y is up */
    private synchronized Path2D outline(int glyph) {
        Path2D path = outlines.get(glyph);
        if (path == null) {
            path = new Path2D(Path2D.WIND_NON_ZERO);
            long font = font();
            int[] points = font == 0 ? null : Typecast.points(font, glyph);
            if (points != null) {
                for (int from = 0, i = 0; i < points.length; i += 3) {
                    if ((points[i + 2] & Typecast.END_OF_CONTOUR) != 0) {
                        contour(path, points, from, i / 3 - from / 3 + 1);
                        from = i + 3;
                    }
                }
            }
            outlines.put(glyph, path);
        }
        return path;
    }

    private static void contour(Path2D path, int[] p, int from, int n) {
        if (n < 2) {
            return;
        }
        // It begins on the curve: at its first point, its last, or between them.
        int end = from + 3 * (n - 1);
        boolean first = (p[from + 2] & Typecast.ON_CURVE) != 0, last = (p[end + 2] & Typecast.ON_CURVE) != 0;
        float sx = first ? p[from] : last ? p[end] : (p[from] + p[end]) / 2f;
        float sy = first ? p[from + 1] : last ? p[end + 1] : (p[from + 1] + p[end + 1]) / 2f;
        path.moveTo(sx, sy);
        float cx = 0, cy = 0;
        boolean open = false;
        for (int i = first ? from + 3 : from; i < (first || !last ? end + 3 : end); i += 3) {
            if ((p[i + 2] & Typecast.ON_CURVE) != 0) {
                if (open) {
                    path.quadTo(cx, cy, p[i], p[i + 1]);
                } else {
                    path.lineTo(p[i], p[i + 1]);
                }
                open = false;
            } else {
                if (open) {
                    path.quadTo(cx, cy, (cx + p[i]) / 2, (cy + p[i + 1]) / 2);
                }
                cx = p[i];
                cy = p[i + 1];
                open = true;
            }
        }
        if (open) {
            path.quadTo(cx, cy, sx, sy);
        }
        path.closePath();
    }
}
