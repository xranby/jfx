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

import com.sun.javafx.text.GlyphLayout;
import com.sun.javafx.text.GlyphLayoutManager;
import com.sun.javafx.text.ScriptMapper;
import com.sun.javafx.text.TextRun;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Fonts by Typecast2, which is in gamp. The glyphs are TrueType's, text has the font's kerning and ligatures, and neither
 * Freetype nor Pango is loaded for that.
 *
 * They are only asked, if they are there, for what Typecast2 does not have yet: fonts with PostScript's outlines, and text whose
 * letters change with their neighbours, such as Arabic's and Devanagari's, or goes from right to left.
 *
 * -Dgamp.font=freetype leaves all to them, as on other platforms.
 */
public class TypecastFactory extends PrismFontFactory {

    private static final String OTHER = "com.sun.javafx.font.freetype.FTFactory";

    private PrismFontFactory other;
    private boolean asked;
    private final ArrayList<String> embedded = new ArrayList<>();

    public static PrismFontFactory getFactory() {
        return new TypecastFactory();
    }

    /** That of Freetype and Pango, or null where they are not */
    private synchronized PrismFontFactory other() {
        if (!asked) {
            asked = true;
            other = getFontFactory(OTHER);
            if (debugFonts) {
                System.err.println("TypecastFactory: Freetype and Pango are " + (other == null ? "not there" : "asked as well"));
            }
            if (other != null) {
                embedded.forEach(other::registerEmbeddedFont);
            }
        }
        return other;
    }

    @Override
    protected PrismFontFile createFontFile(String name, String filename, int index, boolean register, boolean embedded,
                                           boolean copy) throws Exception {
        TypecastFile file = new TypecastFile(name, filename, index, register, embedded, copy);
        if (file.hasOutlines()) {
            return file;
        }
        PrismFontFactory other = other();
        if (other == null) {
            return file;
        }
        if (file.isDecoded()) {
            new File(file.getFileName()).delete();
        }
        return other.createFontFile(name, filename, index, register, embedded, copy);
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
    protected synchronized boolean registerEmbeddedFont(String path) {
        embedded.add(path);
        if (other != null) {
            other.registerEmbeddedFont(path);
        }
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

    private class Layout extends GlyphLayout {

        private GlyphLayout shaper;

        @Override
        public void layout(TextRun run, PGFont font, FontStrike strike, char[] text) {
            if (needsShaper(run, text)) {
                if (shaper == null && other() != null) {
                    shaper = other().createGlyphLayout();
                }
                if (shaper != null) {
                    shaper.layout(run, font, strike, text);
                    return;
                }
            }
            simple(run, font, text);
        }

        private static boolean needsShaper(TextRun run, char[] text) {
            if (!run.isLeftToRight()) {
                return true;
            }
            for (int i = run.getStart(), end = run.getEnd(); i < end; i++) {
                char c = text[i];
                // Variants of a character, and those joined to one picture, are of this kind, too.
                if (ScriptMapper.isComplexCharCode(c) || c >= 0xfe00 && c <= 0xfe0f || c == 0x200d) {
                    return true;
                }
            }
            return false;
        }

        /** One glyph for a character, or for some where the font has one for them, and nearer together where it says so */
        private static void simple(TextRun run, PGFont font, char[] text) {
            FontResource resource = font.getFontResource();
            CharToGlyphMapper mapper = resource.getGlyphMapper();
            int start = run.getStart(), length = run.getLength(), count = 0, script = 0;
            int[] glyphs = new int[length], indices = new int[length];
            for (int i = 0; i < length; i++) {
                int c = text[start + i], at = i;
                if (Character.isHighSurrogate((char) c) && i + 1 < length && Character.isLowSurrogate(text[start + i + 1])) {
                    c = Character.toCodePoint((char) c, text[start + ++i]);
                }
                if (script == 0) {
                    script = OpenTypeLayout.script(c);
                }
                glyphs[count] = mapper.getGlyphCode(c);
                indices[count++] = at;
            }
            // Each part that is of one font by itself: a slot of a composite one
            int n = 0;
            for (int from = 0, to; from < count; from = to) {
                int slot = glyphs[from] >>> 24;
                for (to = from + 1; to < count && glyphs[to] >>> 24 == slot; to++) { }
                OpenTypeLayout tables = tables(resource, slot);
                int k = tables == null ? to - from : tables.ligatures(script, glyphs, indices, from, to);
                System.arraycopy(glyphs, from, glyphs, n, k);
                System.arraycopy(indices, from, indices, n, k);
                n += k;
            }
            float size = font.getSize(), x = 0;
            float[] positions = new float[2 * n + 2];
            for (int i = 0; i < n; i++) {
                if (i > 0 && glyphs[i - 1] >>> 24 == glyphs[i] >>> 24) {
                    OpenTypeLayout tables = tables(resource, glyphs[i] >>> 24);
                    if (tables != null) {
                        x += tables.kerning(script, glyphs[i - 1] & 0xffffff, glyphs[i] & 0xffffff) * size;
                        positions[2 * i] = x;
                    }
                }
                x += resource.getAdvance(glyphs[i], size);
                positions[2 * i + 2] = x;
            }
            run.shape(n, Arrays.copyOf(glyphs, n), positions, Arrays.copyOf(indices, n));
        }

        private static OpenTypeLayout tables(FontResource resource, int slot) {
            if (resource instanceof CompositeFontResource composite) {
                resource = composite.getSlotResource(slot);
            }
            return resource instanceof PrismFontFile file ? OpenTypeLayout.of(file) : null;
        }

        @Override
        public void dispose() {
            if (shaper != null) {
                shaper.dispose();
                shaper = null;
            }
            GlyphLayoutManager.dispose(this);
        }
    }
}
