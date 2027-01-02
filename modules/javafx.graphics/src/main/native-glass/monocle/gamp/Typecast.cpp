/*
 * Copyright (c) 2027, Xerxes Rånby. All rights reserved.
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

// The native side of com.sun.javafx.font.Typecast: fonts by Typecast2, https://jausoft.com/cgit/typecast2.git/about/

#include <jni.h>

#include <fstream>
#include <iterator>
#include <unordered_map>
#include <vector>

#include <jau/font/typecast2/ot/otfontcollection.hpp>
#include <jau/font/typecast2/ot/ttfont.hpp>

using namespace jau::font::typecast2;

namespace {

struct Opened {
    ot::TTFont font;
    std::unordered_map<uint32_t, int32_t> kernings;
};

/** One font of a file, and not all that a collection has */
bool read(ot::TTFont& font, const char* path, uint32_t index) {
    // At once, as Typecast2 takes a few bytes at a time
    std::ifstream file(path, std::ios::binary);
    std::vector<uint8_t> all{std::istreambuf_iterator<char>(file), std::istreambuf_iterator<char>()};
    if (all.empty()) return false;
    jau::io::ByteStream_SecMemory in(all, jau::io::iomode_t::read, jau::lb_endian_t::big);
    if (!in.setMark(in.contentSize())) return false;
    uint32_t at = 0;
    if (ot::table::TTCHeader::isTTC(in)) {
        if (!in.seekMark()) return false;
        const ot::table::TTCHeader header(in);
        if (!header || index >= header.fontCount()) return false;
        at = header.tableDirectory(index);
    }
    return font.read(in, at, 0);
}

ot::Glyph glyph(jlong font, jint number) {
    return reinterpret_cast<Opened*>(font)->font.createGlyph(static_cast<uint16_t>(number));
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_sun_javafx_font_Typecast_open(JNIEnv* env, jclass, jstring file, jint index) {
    const char* path = env->GetStringUTFChars(file, nullptr);
    if (!path) return 0;
    Opened* it = new Opened();
    const bool good = read(it->font, path, static_cast<uint32_t>(index));
    env->ReleaseStringUTFChars(file, path);
    if (!good) {
        delete it;
        return 0;
    }
    const ot::table::KernTable& kern = it->font.kernTable();
    if (const auto* pairs = kern ? kern.subtable0() : nullptr) {
        for (uint16_t i = 0; i < pairs->kerningPairCount(); ++i) {
            if (const auto* p = pairs->kerningPair(i)) it->kernings[uint32_t(p->left()) << 16 | p->right()] = p->value();
        }
    }
    return reinterpret_cast<jlong>(it);
}

JNIEXPORT void JNICALL Java_com_sun_javafx_font_Typecast_close(JNIEnv*, jclass, jlong font) {
    delete reinterpret_cast<Opened*>(font);
}

JNIEXPORT jintArray JNICALL Java_com_sun_javafx_font_Typecast_points(JNIEnv* env, jclass, jlong font, jint number) {
    const ot::Glyph g = glyph(font, number);
    if (g.pointCount() == 0) return nullptr;
    std::vector<jint> all;
    all.reserve(size_t(g.pointCount()) * 3);
    for (uint16_t i = 0; i < g.pointCount(); ++i) {
        const ot::Point& p = g.point(i);
        all.insert(all.end(), {p.x(), p.y(), (p.onCurve() ? 1 : 0) | (p.endOfContour() ? 2 : 0)});
    }
    const jintArray result = env->NewIntArray(static_cast<jsize>(all.size()));
    if (result) env->SetIntArrayRegion(result, 0, static_cast<jsize>(all.size()), all.data());
    return result;
}

JNIEXPORT jintArray JNICALL Java_com_sun_javafx_font_Typecast_bounds(JNIEnv* env, jclass, jlong font, jint number) {
    const ot::Glyph g = glyph(font, number);
    jint box[4] = {0, 0, 0, 0};
    if (g.pointCount() > 0) {
        const jau::math::geom::AABBox3f& b = g.bbox();
        box[0] = jint(b.low().x), box[1] = jint(b.low().y), box[2] = jint(b.high().x), box[3] = jint(b.high().y);
    }
    const jintArray result = env->NewIntArray(4);
    if (result) env->SetIntArrayRegion(result, 0, 4, box);
    return result;
}

JNIEXPORT jint JNICALL Java_com_sun_javafx_font_Typecast_kerning(JNIEnv*, jclass, jlong font, jint left, jint right) {
    const auto& all = reinterpret_cast<Opened*>(font)->kernings;
    const auto it = all.find(uint32_t(left) << 16 | uint32_t(right));
    return it == all.end() ? 0 : it->second;
}

}  // extern "C"
