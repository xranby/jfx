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

import java.util.Arrays;
import java.util.HashMap;

/**
 * What a font says of glyphs that are beside each other: its kerning, by pairs in the table GPOS, and its common ligatures, in GSUB.
 * That is enough for Latin, Greek, Cyrillic and all whose letters keep their forms.
 */
final class OpenTypeLayout {

    private static final HashMap<PrismFontFile, OpenTypeLayout> all = new HashMap<>();

    /** Of one script: each lookup has its tables, of which the first that knows a glyph counts. */
    private record Features(int[][] pairs, int[][] ligatures) { }

    private final PrismFontFile file;
    private final byte[] gpos, gsub;
    private final HashMap<Integer, Features> scripts = new HashMap<>();
    private final HashMap<Long, Integer> kernings = new HashMap<>();
    private final float unit;

    private OpenTypeLayout(PrismFontFile file) {
        this.file = file;
        gpos = table("GPOS");
        gsub = table("GSUB");
        unit = file.getUnitsPerEm();
    }

    static OpenTypeLayout of(PrismFontFile file) {
        synchronized (all) {
            return all.computeIfAbsent(file, OpenTypeLayout::new);
        }
    }

    private byte[] table(String name) {
        byte[] bytes = file.getTableBytes(tag(name));
        return bytes == null || bytes.length < 10 ? null : bytes;
    }

    static int tag(String s) {
        return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3);
    }

    /** The script of a character that says it, and 0 for others, such as numbers */
    static int script(int c) {
        if (!Character.isLetter(c)) {
            return 0;
        }
        return tag(c < 0x370 || c >= 0x1e00 && c < 0x1f00 ? "latn" : c < 0x400 || c >= 0x1f00 && c < 0x2000 ? "grek" : c < 0x530 ? "cyrl" : "DFLT");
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

    private synchronized Features features(int script) {
        Features known = scripts.get(script);
        if (known == null) {
            int[][] pairs = new int[0][], ligatures = pairs;
            try {
                pairs = gpos == null ? pairs : lookups(gpos, script, tag("kern"), 2, 9);
                ligatures = gsub == null ? ligatures : lookups(gsub, script, tag("liga"), 4, 7);
            } catch (ArrayIndexOutOfBoundsException e) {
                // A broken font: then without
            }
            scripts.put(script, known = new Features(pairs, ligatures));
        }
        return known;
    }

    /** The tables of that type which a feature has for a script; of the type "other" are those that say where one is */
    private static int[][] lookups(byte[] b, int script, int feature, int type, int other) {
        int list = u16(b, 4), features = u16(b, 6), lookups = u16(b, 8), at = 0;
        for (int wanted : new int[] {script, tag("DFLT"), tag("latn")}) {
            for (int i = 0; i < u16(b, list) && at == 0; i++) {
                if (s32(b, list + 2 + 6 * i) == wanted) {
                    at = list + u16(b, list + 6 + 6 * i);
                }
            }
        }
        if (at == 0 || u16(b, at) == 0) {
            return new int[0][];
        }
        int language = at + u16(b, at), count = u16(b, lookups);
        boolean[] used = new boolean[count];
        for (int i = 0; i < u16(b, language + 4); i++) {
            int record = features + 2 + 6 * u16(b, language + 6 + 2 * i);
            if (s32(b, record) == feature) {
                int from = features + u16(b, record + 4);
                for (int k = 0; k < u16(b, from + 2); k++) {
                    used[u16(b, from + 4 + 2 * k)] = true;
                }
            }
        }
        int[][] found = new int[count][];
        int n = 0;
        for (int i = 0; i < count; i++) {
            if (used[i]) {
                int lookup = lookups + u16(b, lookups + 2 + 2 * i), m = 0;
                int[] tables = new int[u16(b, lookup + 4)];
                for (int t = 0; t < tables.length; t++) {
                    int table = lookup + u16(b, lookup + 6 + 2 * t), kind = u16(b, lookup);
                    if (kind == other) {
                        kind = u16(b, table + 2);
                        table += s32(b, table + 4);
                    }
                    if (kind == type) {
                        tables[m++] = table;
                    }
                }
                found[n++] = Arrays.copyOf(tables, m);
            }
        }
        return Arrays.copyOf(found, n);
    }

    /** Which one a glyph is in a table of those that are meant, or -1 */
    private static int covered(byte[] b, int table, int glyph) {
        int n = u16(b, table + 2), size = u16(b, table) == 1 ? 2 : 6, low = 0, high = n - 1;
        while (low <= high) {
            int m = (low + high) / 2, at = table + 4 + size * m, first = u16(b, at), last = size == 2 ? first : u16(b, at + 2);
            if (glyph < first) {
                high = m - 1;
            } else if (glyph > last) {
                low = m + 1;
            } else {
                return size == 2 ? m : u16(b, at + 4) + glyph - first;
            }
        }
        return -1;
    }

    //
    // Kerning
    //

    /** How much nearer the second is, for a font of size 1 */
    synchronized float kerning(int script, int a, int b) {
        int[][] pairs = features(script).pairs;
        if (pairs.length == 0 && !(file instanceof TypecastFile)) {
            return 0;
        }
        long key = (long) script << 32 | a << 16 | b;
        Integer known = kernings.get(key);
        if (known == null) {
            int sum = 0;
            try {
                for (int[] tables : pairs) {
                    sum += pair(tables, a, b);
                }
            } catch (ArrayIndexOutOfBoundsException e) {
                sum = 0;
            }
            if (pairs.length == 0) {
                sum = ((TypecastFile) file).kerning(a, b);
            }
            kernings.put(key, known = sum);
        }
        return known / unit;
    }

    private int classOf(int table, int glyph) {
        if (u16(gpos, table) == 1) {
            int i = glyph - u16(gpos, table + 2);
            return i >= 0 && i < u16(gpos, table + 4) ? u16(gpos, table + 6 + 2 * i) : 0;
        }
        for (int low = 0, high = u16(gpos, table + 2) - 1; low <= high; ) {
            int m = (low + high) / 2, at = table + 4 + 6 * m;
            if (glyph < u16(gpos, at)) {
                high = m - 1;
            } else if (glyph > u16(gpos, at + 2)) {
                low = m + 1;
            } else {
                return u16(gpos, at + 4);
            }
        }
        return 0;
    }

    private int pair(int[] tables, int a, int b) {
        for (int t : tables) {
            int set = covered(gpos, t + u16(gpos, t + 2), a), one = u16(gpos, t + 4), two = u16(gpos, t + 6);
            if (set < 0) {
                continue;
            }
            int size1 = 2 * Integer.bitCount(one), size2 = 2 * Integer.bitCount(two), advance = 2 * Integer.bitCount(one & 3);
            if (u16(gpos, t) == 1) {
                int pairSet = t + u16(gpos, t + 10 + 2 * set), record = 2 + size1 + size2;
                for (int low = 0, high = u16(gpos, pairSet) - 1; low <= high; ) {
                    int m = (low + high) / 2, at = pairSet + 2 + record * m, second = u16(gpos, at);
                    if (second == b) {
                        return (one & 4) == 0 ? 0 : s16(gpos, at + 2 + advance);
                    }
                    if (second < b) {
                        low = m + 1;
                    } else {
                        high = m - 1;
                    }
                }
            } else {
                int x = classOf(t + u16(gpos, t + 8), a), y = classOf(t + u16(gpos, t + 10), b), n = u16(gpos, t + 14);
                return (one & 4) == 0 ? 0 : s16(gpos, t + 16 + (x * n + y) * (size1 + size2) + advance);
            }
        }
        return 0;
    }

    //
    // Ligatures
    //

    /** Puts one glyph for several where the font has one. They are of one slot. @return how many there are then, beginning at from */
    int ligatures(int script, int[] glyphs, int[] indices, int from, int to) {
        int n = to - from;
        for (int[] tables : features(script).ligatures) {
            try {
                int k = 0;
                for (int i = 0; i < n; ) {
                    int found = n < 2 ? 0 : ligature(tables, glyphs, from + i, from + n);
                    glyphs[from + k] = found == 0 ? glyphs[from + i] : glyphs[from + i] & 0xff000000 | found & 0xffff;
                    indices[from + k++] = indices[from + i];
                    i += found == 0 ? 1 : found >>> 16;
                }
                n = k;
            } catch (ArrayIndexOutOfBoundsException e) {
                return n;
            }
        }
        return n;
    }

    /** How many glyphs << 16 | the one that is for them, or 0 */
    private int ligature(int[] tables, int[] glyphs, int at, int end) {
        for (int t : tables) {
            int set = covered(gsub, t + u16(gsub, t + 2), glyphs[at] & 0xffffff);
            if (set < 0) {
                continue;
            }
            int table = t + u16(gsub, t + 6 + 2 * set);
            next:
            for (int i = 0; i < u16(gsub, table); i++) {
                int one = table + u16(gsub, table + 2 + 2 * i), parts = u16(gsub, one + 2);
                if (parts < 2 || at + parts > end) {
                    continue;
                }
                for (int k = 1; k < parts; k++) {
                    if ((glyphs[at + k] & 0xffffff) != u16(gsub, one + 2 + 2 * k)) {
                        continue next;
                    }
                }
                return parts << 16 | u16(gsub, one);
            }
        }
        return 0;
    }
}
