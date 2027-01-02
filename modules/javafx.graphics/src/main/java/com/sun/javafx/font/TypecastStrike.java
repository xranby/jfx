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

final class TypecastStrike extends PrismFontStrike<TypecastFile> {
    TypecastStrike(TypecastFile file, float size, BaseTransform tx, int mode, FontStrikeDesc desc) {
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
        return new TypecastGlyph(this, code);
    }

    @Override
    protected Path2D createGlyphOutline(int code) {
        return getFontResource().createGlyphOutline(code, getSize());
    }

    Path2D outline(int code) {
        return createGlyphOutline(code);
    }
}
