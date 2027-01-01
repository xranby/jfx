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
import com.sun.javafx.geom.transform.Affine2D;
import com.sun.javafx.geom.transform.BaseTransform;
import com.sun.javafx.text.GlyphLayout;
import com.sun.javafx.text.TextRun;
import java.util.Arrays;
import java.util.HashMap;

/**
 * Fonts where there is no Freetype, Pango or fontconfig, as in a web page: TrueType outlines and kerning, read in Java. The
 * fonts there are is said as for embedded fonts: -Dprism.embeddedfonts=true -Dprism.useFontConfig=false -Dprism.fontdir=DIR.
 */
public class OutlineFactory extends PrismFontFactory {

    public static PrismFontFactory getFactory() {
        return new OutlineFactory();
    }

    @Override
    protected PrismFontFile createFontFile(String name, String filename, int index, boolean register, boolean embedded,
                                           boolean copy) throws Exception {
        return new OutlineFile(name, filename, index, register, embedded, copy);
    }

    @Override
    public GlyphLayout createGlyphLayout() {
        return new Layout();
    }

    @Override
    public boolean isLCDTextSupported() {
        return false;
    }

    @Override
    protected boolean registerEmbeddedFont(String path) {
        return true;
    }

    @Override
    public FontFallbackInfo getFallbacks(FontResource primary) {
        FontFallbackInfo info = new FontFallbackInfo();
        FontConfigManager.FcCompFont font = FontConfigManager.getFontConfigFont("sans", primary.isBold(), primary.isItalic());
        if (font != null && font.allFonts != null) {
            for (FontConfigManager.FontConfigFont f : font.allFonts) {
                info.add(f.fullName, f.fontFile, null);
            }
        }
        return info;
    }

    /** One glyph for a character, from left to right, and nearer together where the font says so. */
    private static class Layout extends GlyphLayout {
        @Override
        public void layout(TextRun run, PGFont font, FontStrike strike, char[] text) {
            FontResource resource = font.getFontResource();
            CharToGlyphMapper mapper = resource.getGlyphMapper();
            int start = run.getStart(), length = run.getLength(), count = 0;
            int[] glyphs = new int[length], indices = new int[length];
            float[] positions = new float[2 * length + 2];
            float size = font.getSize(), x = 0;
            for (int i = 0; i < length; i++) {
                int c = text[start + i], at = i;
                if (Character.isHighSurrogate((char) c) && i + 1 < length && Character.isLowSurrogate(text[start + i + 1])) {
                    c = Character.toCodePoint((char) c, text[start + ++i]);
                }
                int glyph = mapper.getGlyphCode(c);
                if (count > 0) {
                    x += kerning(resource, glyphs[count - 1], glyph, size);
                    positions[2 * count] = x;
                }
                glyphs[count] = glyph;
                indices[count++] = at;
                x += resource.getAdvance(glyph, size);
                positions[2 * count] = x;
            }
            run.shape(count, Arrays.copyOf(glyphs, count), Arrays.copyOf(positions, 2 * count + 2), Arrays.copyOf(indices, count));
        }

        private static float kerning(FontResource resource, int a, int b, float size) {
            if (resource instanceof CompositeFontResource composite) {
                if (a >>> 24 != b >>> 24) {
                    return 0;
                }
                resource = composite.getSlotResource(a >>> 24);
            }
            return resource instanceof OutlineFile file ? file.kerning(a & 0xffffff, b & 0xffffff) * size / file.getUnitsPerEm() : 0;
        }
    }
}

class OutlineFile extends PrismFontFile {
    private byte[] glyf, loca, gpos;
    private boolean longLoca;
    private int[] pairs;
    private final HashMap<Integer, Integer> kernings = new HashMap<>();
    private final HashMap<Integer, Path2D> outlines = new HashMap<>();

    OutlineFile(String name, String filename, int index, boolean register, boolean embedded, boolean copy) throws Exception {
        super(name, filename, index, register, embedded, copy);
    }

    private static int tag(String s) {
        return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3);
    }

    private static int u16(byte[] b, int at) {
        return (b[at] & 255) << 8 | b[at + 1] & 255;
    }

    private static int s16(byte[] b, int at) {
        return b[at] << 8 | b[at + 1] & 255;
    }

    private static int s32(byte[] b, int at) {
        return u16(b, at) << 16 | u16(b, at + 2);
    }

    @Override
    protected PrismFontStrike<?> createStrike(float size, BaseTransform transform, int mode, FontStrikeDesc desc) {
        return new OutlineStrike(this, size, transform, mode, desc);
    }

    private synchronized int place(int glyph) {
        if (glyf == null) {
            glyf = getTableBytes(tag("glyf"));
            loca = getTableBytes(tag("loca"));
            longLoca = getIndexToLocFormat() == 1;
            if (glyf == null || loca == null) {
                glyf = loca = new byte[0];
            }
        }
        int size = longLoca ? 4 : 2;
        if (glyph < 0 || (glyph + 2) * size > loca.length) {
            return -1;
        }
        int a = longLoca ? s32(loca, glyph * 4) : u16(loca, glyph * 2) * 2, b = longLoca ? s32(loca, glyph * 4 + 4) : u16(loca, glyph * 2 + 2) * 2;
        return b > a ? a : -1;
    }

    @Override
    protected int[] createGlyphBoundingBox(int glyph) {
        int p = place(glyph);
        return p < 0 ? new int[4] : new int[] {s16(glyf, p + 2), s16(glyf, p + 4), s16(glyf, p + 6), s16(glyf, p + 8)};
    }

    /** In units of the font, and y is up */
    private synchronized Path2D outline(int glyph, int depth) {
        Path2D known = outlines.get(glyph);
        if (known != null) {
            return known;
        }
        Path2D path = new Path2D(Path2D.WIND_NON_ZERO);
        int p = place(glyph);
        if (p >= 0 && depth < 8) {
            int contours = s16(glyf, p);
            if (contours >= 0) {
                simple(path, p + 10, contours);
            } else {
                compound(path, p + 10, depth);
            }
        }
        outlines.put(glyph, path);
        return path;
    }

    private void simple(Path2D path, int p, int contours) {
        int[] ends = new int[contours];
        for (int i = 0; i < contours; i++, p += 2) {
            ends[i] = u16(glyf, p);
        }
        int n = contours == 0 ? 0 : ends[contours - 1] + 1;
        p += 2 + u16(glyf, p);
        byte[] flags = new byte[n];
        for (int i = 0; i < n; ) {
            byte f = glyf[p++];
            flags[i++] = f;
            if ((f & 8) != 0) {
                for (int k = glyf[p++] & 255; k > 0; k--) {
                    flags[i++] = f;
                }
            }
        }
        int[] x = new int[n], y = new int[n];
        for (int axis = 0; axis < 2; axis++) {
            int is = axis == 0 ? 2 : 4, same = axis == 0 ? 16 : 32, v = 0;
            int[] to = axis == 0 ? x : y;
            for (int i = 0; i < n; i++) {
                if ((flags[i] & is) != 0) {
                    int d = glyf[p++] & 255;
                    v += (flags[i] & same) != 0 ? d : -d;
                } else if ((flags[i] & same) == 0) {
                    v += s16(glyf, p);
                    p += 2;
                }
                to[i] = v;
            }
        }
        for (int c = 0, from = 0; c < contours; from = ends[c++] + 1) {
            int k = ends[c] - from + 1;
            if (k < 2) {
                continue;
            }
            // It begins on the curve: at its first point, its last, or between them.
            boolean first = (flags[from] & 1) != 0, last = (flags[from + k - 1] & 1) != 0;
            int begin = first ? 1 : 0, points = first ? k - 1 : last ? k - 1 : k;
            float sx = first ? x[from] : last ? x[from + k - 1] : (x[from] + x[from + k - 1]) / 2f;
            float sy = first ? y[from] : last ? y[from + k - 1] : (y[from] + y[from + k - 1]) / 2f;
            path.moveTo(sx, sy);
            float cx = 0, cy = 0;
            boolean open = false;
            for (int i = 0; i < points; i++) {
                int q = from + begin + i;
                if ((flags[q] & 1) != 0) {
                    if (open) {
                        path.quadTo(cx, cy, x[q], y[q]);
                    } else {
                        path.lineTo(x[q], y[q]);
                    }
                    open = false;
                } else {
                    if (open) {
                        path.quadTo(cx, cy, (cx + x[q]) / 2, (cy + y[q]) / 2);
                    }
                    cx = x[q];
                    cy = y[q];
                    open = true;
                }
            }
            if (open) {
                path.quadTo(cx, cy, sx, sy);
            }
            path.closePath();
        }
    }

    private void compound(Path2D path, int p, int depth) {
        for (int flags = 32; (flags & 32) != 0; ) {
            flags = u16(glyf, p);
            int part = u16(glyf, p + 2);
            p += 4;
            float dx, dy, xx = 1, yx = 0, xy = 0, yy = 1;
            if ((flags & 1) != 0) {
                dx = s16(glyf, p);
                dy = s16(glyf, p + 2);
                p += 4;
            } else {
                dx = glyf[p];
                dy = glyf[p + 1];
                p += 2;
            }
            if ((flags & 2) == 0) {
                dx = dy = 0;    // (points to be laid on each other: rare)
            }
            if ((flags & 8) != 0) {
                xx = yy = s16(glyf, p) / 16384f;
                p += 2;
            } else if ((flags & 64) != 0) {
                xx = s16(glyf, p) / 16384f;
                yy = s16(glyf, p + 2) / 16384f;
                p += 4;
            } else if ((flags & 128) != 0) {
                xx = s16(glyf, p) / 16384f;
                yx = s16(glyf, p + 2) / 16384f;
                xy = s16(glyf, p + 4) / 16384f;
                yy = s16(glyf, p + 6) / 16384f;
                p += 8;
            }
            path.append(outline(part, depth + 1).getPathIterator(new Affine2D(xx, yx, xy, yy, dx, dy)), false);
        }
    }

    Path2D createGlyphOutline(int glyph, float size) {
        float s = size / getUnitsPerEm();
        Path2D path = new Path2D(outline(glyph, 0));
        path.transform(BaseTransform.getScaleInstance(s, -s));
        return path;
    }

    //
    // Kerning: the font's pairs (GPOS, lookups of type 2 of the feature 'kern')
    //

    synchronized int kerning(int a, int b) {
        if (pairs == null) {
            gpos = getTableBytes(tag("GPOS"));
            pairs = gpos == null ? new int[0] : pairTables();
        }
        if (pairs.length == 0) {
            return 0;
        }
        int key = a << 16 | b;
        Integer known = kernings.get(key);
        if (known == null) {
            kernings.put(key, known = find(a, b));
        }
        return known;
    }

    private int[] pairTables() {
        int features = u16(gpos, 6), lookups = u16(gpos, 8), n = 0;
        int[] found = new int[256];
        boolean[] seen = new boolean[u16(gpos, lookups)];
        for (int i = 0; i < u16(gpos, features); i++) {
            int record = features + 2 + 6 * i;
            if (s32(gpos, record) != tag("kern")) {
                continue;
            }
            int feature = features + u16(gpos, record + 4);
            for (int k = 0; k < u16(gpos, feature + 2); k++) {
                int number = u16(gpos, feature + 4 + 2 * k);
                if (number >= seen.length || seen[number]) {
                    continue;
                }
                seen[number] = true;
                int lookup = lookups + u16(gpos, lookups + 2 + 2 * number), type = u16(gpos, lookup);
                for (int t = 0; t < u16(gpos, lookup + 4) && n < found.length; t++) {
                    int table = lookup + u16(gpos, lookup + 6 + 2 * t), kind = type;
                    if (type == 9) {
                        kind = u16(gpos, table + 2);
                        table += s32(gpos, table + 4);
                    }
                    if (kind == 2) {
                        found[n++] = table;
                    }
                }
            }
        }
        return Arrays.copyOf(found, n);
    }

    private int covered(int table, int glyph) {
        int n = u16(gpos, table + 2), size = u16(gpos, table) == 1 ? 2 : 6, low = 0, high = n - 1;
        while (low <= high) {
            int m = (low + high) / 2, at = table + 4 + size * m, first = u16(gpos, at), last = size == 2 ? first : u16(gpos, at + 2);
            if (glyph < first) {
                high = m - 1;
            } else if (glyph > last) {
                low = m + 1;
            } else {
                return size == 2 ? m : u16(gpos, at + 4) + glyph - first;
            }
        }
        return -1;
    }

    private int classOf(int table, int glyph) {
        if (u16(gpos, table) == 1) {
            int i = glyph - u16(gpos, table + 2);
            return i >= 0 && i < u16(gpos, table + 4) ? u16(gpos, table + 6 + 2 * i) : 0;
        }
        for (int i = 0, at = table + 4; i < u16(gpos, table + 2); i++, at += 6) {
            if (glyph >= u16(gpos, at) && glyph <= u16(gpos, at + 2)) {
                return u16(gpos, at + 4);
            }
        }
        return 0;
    }

    private int find(int a, int b) {
        for (int t : pairs) {
            int set = covered(t + u16(gpos, t + 2), a), one = u16(gpos, t + 4), two = u16(gpos, t + 6);
            if (set < 0 || (one & 4) == 0) {
                continue;
            }
            int size1 = 2 * Integer.bitCount(one), size2 = 2 * Integer.bitCount(two), advance = 2 * Integer.bitCount(one & 3);
            if (u16(gpos, t) == 1) {
                int pairSet = t + u16(gpos, t + 10 + 2 * set), record = 2 + size1 + size2;
                for (int low = 0, high = u16(gpos, pairSet) - 1; low <= high; ) {
                    int m = (low + high) / 2, at = pairSet + 2 + record * m, second = u16(gpos, at);
                    if (second == b) {
                        return s16(gpos, at + 2 + advance);
                    }
                    if (second < b) {
                        low = m + 1;
                    } else {
                        high = m - 1;
                    }
                }
            } else {
                int x = classOf(t + u16(gpos, t + 8), a), y = classOf(t + u16(gpos, t + 10), b), n = u16(gpos, t + 14);
                return s16(gpos, t + 16 + (x * n + y) * (size1 + size2) + advance);
            }
        }
        return 0;
    }
}

class OutlineStrike extends PrismFontStrike<OutlineFile> {
    OutlineStrike(OutlineFile file, float size, BaseTransform tx, int mode, FontStrikeDesc desc) {
        super(file, size, tx, mode, desc);
        float most = PrismFontFactory.getFontSizeLimit();
        BaseTransform t = getTransform();
        drawShapes = size * Math.max(Math.max(Math.abs(t.getMxx()), Math.abs(t.getMyx())), Math.max(Math.abs(t.getMxy()), Math.abs(t.getMyy()))) > most;
    }

    @Override
    protected DisposerRecord createDisposer(FontStrikeDesc desc) {
        return null;
    }

    @Override
    protected Glyph createGlyph(int code) {
        return new OutlineGlyph(this, code);
    }

    @Override
    protected Path2D createGlyphOutline(int code) {
        return getFontResource().createGlyphOutline(code, getSize());
    }

    Path2D outline(int code) {
        return createGlyphOutline(code);
    }
}

class OutlineGlyph implements Glyph {
    private static final int ROWS = 4, PARTS = 16;
    private final OutlineStrike strike;
    private final int code;
    private byte[] pixels;
    private int left, top, width, height;

    OutlineGlyph(OutlineStrike strike, int code) {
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
