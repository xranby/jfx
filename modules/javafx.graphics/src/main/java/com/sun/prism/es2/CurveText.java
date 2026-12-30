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
package com.sun.prism.es2;

import com.sun.javafx.font.CharToGlyphMapper;
import com.sun.javafx.font.CompositeGlyphMapper;
import com.sun.javafx.font.FontResource;
import com.sun.javafx.font.FontStrike;
import com.sun.javafx.font.Glyph;
import com.sun.javafx.geom.BaseBounds;
import com.sun.javafx.geom.Path2D;
import com.sun.javafx.geom.PathIterator;
import com.sun.javafx.geom.Point2D;
import com.sun.javafx.geom.Shape;
import com.sun.javafx.geom.transform.BaseTransform;
import com.sun.javafx.scene.text.GlyphList;
import com.sun.prism.RTTexture;
import com.sun.prism.Texture;
import com.sun.prism.impl.VertexBuffer;
import com.sun.prism.paint.Color;
import java.util.Arrays;
import java.util.HashMap;

/**
 * Text from outlines, at any size and angle, by gamp's NURBS curves.
 *
 * gamp makes triangles of a glyph's outline, with its quadratic curves for a shader to evaluate. That is
 * done once for each glyph of a font: the GPU draws the same triangles at whatever size
 * there is to be, into an atlas from which the text gets its coverage. So text that grows
 * or turns costs the GPU a few triangles more, and the CPU next to nothing, and all that
 * Prism can paint with or clip by works as before.
 *
 * -Dgamp.text=false leaves text to FreeType's bitmaps, and -Dgamp.text.verbose=true tells
 * how each glyph is drawn. -Dgamp.text.samples=2 takes 4 samples of a pixel and not 16, for a GPU
 * that has much moving text to draw.
 */
final class CurveText {

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("gamp.text", "true"))
            && "Gamp".equals(System.getProperty("monocle.platform"))
            && "monocle".equals(com.sun.javafx.PlatformUtil.getEmbeddedType());

    private static final boolean VERBOSE = Boolean.getBoolean("gamp.text.verbose");

    /** For each pixel, across and down. */
    private static final int SAMPLES = Integer.getInteger("gamp.text.samples", 4) == 2 ? 2 : 4;
    private static final int ATLAS = 1024;
    /** The size that outlines are asked for in. */
    private static final float UNIT = 64;
    /** Places in a pixel where a glyph can begin. */
    private static final int STEPS = 4;
    /** Pixels, for a glyph: what the largest canvas of CurveText.cpp has room for. */
    private static final int LARGEST = 2048 / SAMPLES;
    /** Floats for a glyph to draw: Job in CurveText.cpp. */
    private static final int JOB = 11;

    /** A glyph's triangles, and its bounds, for a font of size 1. */
    private record Outline(int number, float x0, float y0, float x1, float y1) { }
    private static final Outline EMPTY = new Outline(-2, 0, 0, 0, 0), IMPOSSIBLE = new Outline(-1, 0, 0, 0, 0);

    /** Where in the atlas a glyph is, and where that is from its origin. */
    private record Cell(int x, int y, int width, int height, int left, int top) { }
    private static final Cell NOTHING = new Cell(0, 0, 0, 0, 0, 0);

    private record Look(FontResource font, float xx, float xy, float yx, float yy) { }

    // Outlines stay, as their triangles do.
    private static final HashMap<FontResource, HashMap<Integer, Outline>> outlines = new HashMap<>();

    private final ES2Context context;
    private RTTexture atlas;
    private final HashMap<Look, HashMap<Long, Cell>> cells = new HashMap<>();
    private int rowX, rowY, rowHeight;
    private float[] jobs = new float[32 * JOB];
    private int jobCount;
    private boolean broken;

    private CurveText(ES2Context context) {
        this.context = context;
        broken = !nPrepare(SAMPLES);
    }

    static CurveText create(ES2Context context) {
        return ENABLED ? new CurveText(context) : null;
    }

    private static native int nOutline(byte[] segments, int count, float[] coordinates);
    /** With the context current: whether it can. */
    private static native boolean nPrepare(int samples);
    private static native boolean nDraw(int framebuffer, int width, int height, float[] jobs, int count);

    /** @return false if it is for others to draw, and nothing was done */
    boolean draw(ES2Graphics g, GlyphList gl, FontStrike strike, float x, float y, BaseTransform tx, boolean moved,
                 BaseBounds clip, Color textColor, Color selectColor, int selectStart, int selectEnd,
                 float bx, float by, float bw, float bh) {
        if (broken || !tx.is2D()) return false;
        float size = strike.getSize();
        Look look = new Look(strike.getFontResource(), (float) tx.getMxx() * size, (float) tx.getMxy() * size,
                             (float) tx.getMyx() * size, (float) tx.getMyy() * size);
        int count = gl.getGlyphCount();
        HashMap<Integer, Outline> font = outlines.computeIfAbsent(look.font, f -> new HashMap<>());
        // All or nothing.
        for (int i = 0; i < count; i++) {
            Outline o = outline(font, look.font, gl.getGlyphCode(i));
            if (o == IMPOSSIBLE) return false;
            if (o != EMPTY && Math.max(width(o, look), height(o, look)) > LARGEST - 4) return false;
        }
        if (atlas == null || atlas.isSurfaceLost()) {
            atlas = context.getResourceFactory().createRTTexture(ATLAS, ATLAS, Texture.WrapMode.CLAMP_NOT_NEEDED);
            if (atlas == null) return false;
            atlas.contentsUseful();
            atlas.makePermanent();
            atlas.setLinearFiltering(false);
            clear();
        } else {
            atlas.lock();
        }
        try {
            HashMap<Long, Cell> look_cells = cells.computeIfAbsent(look, k -> new HashMap<>());
            Cell[] found = new Cell[count];
            int[] at = new int[2 * count];
            Point2D pt = new Point2D();
            int from = 0;
            for (int i = 0; i < count; i++) {
                int code = gl.getGlyphCode(i);
                Outline o = font.get(code);
                if (o == EMPTY) continue;
                float px = x + gl.getPosX(i), py = y + gl.getPosY(i);
                if (moved && clip != null) {
                    float left = px + (float) tx.getMxt() + o.x0 * size, right = px + (float) tx.getMxt() + o.x1 * size;
                    if (left > clip.getMaxX() + 1 || right < clip.getMinX() - 1) continue;
                }
                pt.setLocation(px, py);
                tx.transform(pt, pt);
                // A baseline is sharp on a whole pixel. If the text is turned or scaled there are steps for it too.
                int stepX = Math.round(pt.x * STEPS), stepY = moved ? Math.round(pt.y) * STEPS : Math.round(pt.y * STEPS);
                int inX = Math.floorMod(stepX, STEPS), inY = Math.floorMod(stepY, STEPS);
                at[2 * i] = Math.floorDiv(stepX, STEPS);
                at[2 * i + 1] = Math.floorDiv(stepY, STEPS);
                long key = ((long) code << 8) | (inX << 4) | inY;
                Cell cell = look_cells.get(key);
                if (cell == null) {
                    cell = allocate(o, look, (float) inX / STEPS, (float) inY / STEPS);
                    if (cell == null) {
                        // The atlas is full. What is in it is drawn first, and it begins anew.
                        finish(g, gl, found, at, from, i, textColor, selectColor, selectStart, selectEnd, bx, by, bw, bh);
                        context.flushVertexBuffer();
                        clear();
                        look_cells = new HashMap<>();
                        cells.put(look, look_cells);
                        from = i;
                        cell = allocate(o, look, (float) inX / STEPS, (float) inY / STEPS);
                        if (cell == null) return true;
                    }
                    look_cells.put(key, cell);
                }
                found[i] = cell;
            }
            finish(g, gl, found, at, from, count, textColor, selectColor, selectStart, selectEnd, bx, by, bw, bh);
            return true;
        } finally {
            atlas.unlock();
        }
    }

    private void clear() {
        cells.clear();
        rowX = rowY = rowHeight = 0;
        jobCount = 0;
    }

    private static float width(Outline o, Look l) {
        return Math.abs(l.xx) * (o.x1 - o.x0) + Math.abs(l.xy) * (o.y1 - o.y0);
    }

    private static float height(Outline o, Look l) {
        return Math.abs(l.yx) * (o.x1 - o.x0) + Math.abs(l.yy) * (o.y1 - o.y0);
    }

    /** A place for the glyph, which is noted down to be drawn there; null if there is none. */
    private Cell allocate(Outline o, Look l, float inX, float inY) {
        float left = inX + Math.min(l.xx * o.x0, l.xx * o.x1) + Math.min(l.xy * o.y0, l.xy * o.y1);
        float top = inY + Math.min(l.yx * o.x0, l.yx * o.x1) + Math.min(l.yy * o.y0, l.yy * o.y1);
        int x0 = (int) Math.floor(left), y0 = (int) Math.floor(top);
        int w = (int) Math.ceil(left + width(o, l)) - x0, h = (int) Math.ceil(top + height(o, l)) - y0;
        if (w <= 0 || h <= 0) return NOTHING;
        int size = Math.min(atlas.getPhysicalWidth(), atlas.getPhysicalHeight());
        if (rowX + w > size) {
            rowX = 0;
            rowY += rowHeight + 1;
            rowHeight = 0;
        }
        if (rowX + w > size || rowY + h > size) return null;
        Cell cell = new Cell(rowX, rowY, w, h, x0, y0);
        rowX += w + 1;
        rowHeight = Math.max(rowHeight, h);
        if ((jobCount + 1) * JOB > jobs.length) jobs = Arrays.copyOf(jobs, jobs.length * 2);
        int j = jobCount++ * JOB;
        jobs[j] = o.number;
        jobs[j + 1] = l.xx;
        jobs[j + 2] = l.xy;
        jobs[j + 3] = l.yx;
        jobs[j + 4] = l.yy;
        jobs[j + 5] = inX - x0;
        jobs[j + 6] = inY - y0;
        jobs[j + 7] = cell.x;
        jobs[j + 8] = cell.y;
        jobs[j + 9] = w;
        jobs[j + 10] = h;
        return cell;
    }

    /**
     * Has the GPU draw what the atlas lacks. That is right before the quads that show it are drawn, so
     * that it is once for all texts of a color: for a Raspberry Pi's GPU each change of what it draws to is work.
     */
    void drawPending() {
        if (jobCount == 0) return;
        int count = jobCount;
        jobCount = 0;
        atlas.lock();
        boolean drawn = !atlas.isSurfaceLost()
                && nDraw(((ES2RTTexture) atlas).getFboID(), atlas.getPhysicalWidth(), atlas.getPhysicalHeight(), jobs, count);
        atlas.unlock();
        if (!drawn && !atlas.isSurfaceLost()) {
            System.err.println("CurveText: the GPU cannot draw curves, so text is left to FreeType");
            broken = true;
        }
    }

    /** Draws the text from the atlas. */
    private void finish(ES2Graphics g, GlyphList gl, Cell[] found, int[] at, int from, int to,
                           Color textColor, Color selectColor, int selectStart, int selectEnd,
                           float bx, float by, float bw, float bh) {
        context.validatePaintOp(g, BaseTransform.IDENTITY_TRANSFORM, atlas, bx, by, bw, bh);
        VertexBuffer vb = context.getVertexBuffer();
        float tw = atlas.getPhysicalWidth(), th = atlas.getPhysicalHeight();
        Color current = null;
        for (int i = from; i < to; i++) {
            Cell c = found[i];
            if (c == null || c == NOTHING) continue;
            if (selectColor != null && textColor != null) {
                int offset = gl.getCharOffset(i);
                Color color = selectStart <= offset && offset < selectEnd ? selectColor : textColor;
                if (color != current) {
                    vb.setPerVertexColor(color, 1.0f);
                    current = color;
                }
            }
            float dx = at[2 * i] + c.left, dy = at[2 * i + 1] + c.top;
            vb.addQuad(dx, dy, dx + c.width, dy + c.height,
                       c.x / tw, c.y / th, (c.x + c.width) / tw, (c.y + c.height) / th);
        }
    }

    private static Outline outline(HashMap<Integer, Outline> font, FontResource resource, int code) {
        Outline known = font.get(code);
        if (known != null) return known;
        Outline made = EMPTY;
        if ((code & CompositeGlyphMapper.GLYPHMASK) != CharToGlyphMapper.INVISIBLE_GLYPH_ID) {
            made = resource.isColorGlyph(code) ? IMPOSSIBLE : make(resource, code);
        }
        font.put(code, made);
        return made;
    }

    private static Outline make(FontResource resource, int code) {
        Glyph glyph = resource.getStrike(UNIT, BaseTransform.IDENTITY_TRANSFORM, FontResource.AA_GREYSCALE).getGlyph(code);
        Shape shape = glyph == null ? null : glyph.getShape();
        if (shape == null) return EMPTY;
        byte[] segments = new byte[64];
        float[] coordinates = new float[256];
        int s = 0, c = 0;
        float x0 = Float.MAX_VALUE, y0 = x0, x1 = -x0, y1 = -x0;
        for (PathIterator it = shape.getPathIterator(null); !it.isDone(); it.next()) {
            if (s == segments.length) segments = Arrays.copyOf(segments, 2 * s);
            if (c + 6 > coordinates.length) coordinates = Arrays.copyOf(coordinates, 2 * coordinates.length);
            float[] into = new float[6];
            int kind = it.currentSegment(into);
            int numbers = switch (kind) {
                case PathIterator.SEG_MOVETO, PathIterator.SEG_LINETO -> 2;
                case PathIterator.SEG_QUADTO -> 4;
                case PathIterator.SEG_CUBICTO -> 6;
                default -> 0;
            };
            segments[s++] = (byte) kind;
            for (int k = 0; k < numbers; k += 2) {
                float px = into[k] / UNIT, py = into[k + 1] / UNIT;
                coordinates[c++] = px;
                coordinates[c++] = py;
                x0 = Math.min(x0, px);
                y0 = Math.min(y0, py);
                x1 = Math.max(x1, px);
                y1 = Math.max(y1, py);
            }
        }
        if (c < 6) return EMPTY;
        int number = nOutline(segments, s, Arrays.copyOf(coordinates, c));
        if (VERBOSE) {
            System.err.println("CurveText: glyph " + code + " of " + resource.getFullName()
                    + (number < 0 ? " is left to FreeType: its outline crosses itself" : " by curves"));
        }
        return number < 0 ? IMPOSSIBLE : new Outline(number, x0, y0, x1, y1);
    }
}
