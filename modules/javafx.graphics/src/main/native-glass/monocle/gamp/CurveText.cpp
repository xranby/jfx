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

// The native side of com.sun.prism.es2.CurveText: glyphs from gamp's curve triangles.
//
// gamp's OutlineShape makes triangles of an outline: plain ones for its inside, and one for each of its
// quadratic curves, whose fragments a shader keeps or not by which side of the curve they are on. So
// the same few triangles are right at any size.
//
// As gamp's renderer does, a first pass draws them larger into a texture of its own, and a second one
// smoothes that into where it belongs.

#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <vector>

#include <GLES2/gl2.h>

#include <gamp/graph/OutlineShape.hpp>

using namespace gamp::graph;

namespace {

int samples = 4;  // in each direction, for a pixel: or 2

struct Point { float x, y, u, v; };
struct Glyph { GLint first; GLsizei count; };

std::vector<Point> points;
std::vector<Glyph> glyphs;

struct Pass { GLuint program = 0; GLint a = -1, b = -1; } curves, smooth;
GLuint buffer = 0;
struct Canvas { int size; GLuint texture = 0, fbo = 0; } canvases[] = {{256}, {1024}, {2048}};
bool ready = false, failed = false;

const char* const curves_vertex = R"(
attribute vec4 point;      // where, and the curve's parameters
varying vec2 curve;
void main() { curve = point.zw; gl_Position = vec4(point.xy, 0.0, 1.0); }
)";
// gamp's curverenderer01-pass1-curve_simple.glsl, for coverage only
const char* const curves_fragment = R"(
#extension GL_OES_standard_derivatives : enable
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 curve;
void main() {
    float a = 1.0;
    if (curve.x != 0.0 || curve.y != 0.0) {
        vec2 rtex = vec2(abs(curve.x), abs(curve.y) - 0.1);
        float position = rtex.y - rtex.x * (1.0 - rtex.x);
#ifdef GL_OES_standard_derivatives
        vec2 dtx = dFdx(rtex), dty = dFdy(rtex);
        vec2 f = vec2(dtx.y - dtx.x + 2.0 * rtex.x * dtx.x, dty.y - dty.x + 2.0 * rtex.x * dty.x);
        a = clamp(0.5 - position / max(length(f), 1e-6) * sign(curve.y), 0.0, 1.0);
#else
        a = position * sign(curve.y) <= 0.0 ? 1.0 : 0.0;
#endif
    }
    gl_FragColor = vec4(a);
}
)";
const char* const smooth_vertex = R"(
attribute vec4 point;
varying vec2 at;
void main() { at = point.zw; gl_Position = vec4(point.xy, 0.0, 1.0); }
)";
// Each of the four is between four texels: the mean of all sixteen. With 2 samples each is one of four.
const char* const smooth_fragment = R"(
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 at;
uniform sampler2D canvas;
uniform float texel;
void main() {
    gl_FragColor = 0.25 * (texture2D(canvas, at + vec2(-texel, -texel)) + texture2D(canvas, at + vec2(texel, -texel))
                         + texture2D(canvas, at + vec2(-texel, texel)) + texture2D(canvas, at + vec2(texel, texel)));
}
)";

GLuint shader(GLenum type, const char* source) {
    const GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &source, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (ok) return s;
    char log[1024] = "";
    glGetShaderInfoLog(s, sizeof log, nullptr, log);
    fprintf(stderr, "CurveText: %s\n", log);
    glDeleteShader(s);
    return 0;
}

GLuint program(const char* vertex, const char* fragment) {
    const GLuint v = shader(GL_VERTEX_SHADER, vertex), f = shader(GL_FRAGMENT_SHADER, fragment);
    if (!v || !f) return 0;
    const GLuint p = glCreateProgram();
    glAttachShader(p, v);
    glAttachShader(p, f);
    glBindAttribLocation(p, 0, "point");
    glLinkProgram(p);
    glDeleteShader(v);
    glDeleteShader(f);
    GLint ok = 0;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    return ok ? p : 0;
}

bool prepare() {
    if (ready || failed) return ready;
    curves.program = program(curves_vertex, curves_fragment);
    smooth.program = program(smooth_vertex, smooth_fragment);
    if (!curves.program || !smooth.program) return failed = true, false;
    smooth.a = glGetUniformLocation(smooth.program, "canvas");
    smooth.b = glGetUniformLocation(smooth.program, "texel");
    glGenBuffers(1, &buffer);
    return ready = true;
}

bool prepare(Canvas& c) {
    if (c.fbo) return true;
    GLint most = 0;
    glGetIntegerv(GL_MAX_TEXTURE_SIZE, &most);
    if (most < c.size) return false;
    glGenTextures(1, &c.texture);
    glBindTexture(GL_TEXTURE_2D, c.texture);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, c.size, c.size, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glGenFramebuffers(1, &c.fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, c.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, c.texture, 0);
    if (glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) return true;
    glDeleteFramebuffers(1, &c.fbo);
    glDeleteTextures(1, &c.texture);
    c.fbo = c.texture = 0;
    return false;
}

// Prism remembers what it set, so all has to be as it was.
class Saved {
    GLint m_program, m_buffer, m_fbo, m_view[4], m_active, m_texture, m_blend[4], m_equation[2];
    GLfloat m_clear[4];
    GLboolean m_mask[4], m_on[4];
    static constexpr GLenum caps[4] = {GL_BLEND, GL_SCISSOR_TEST, GL_DEPTH_TEST, GL_CULL_FACE};
    struct { GLint on, size, type, normalized, stride, buffer; void* at; } m_attr[8];
    GLint m_attrs;

  public:
    Saved() {
        glGetIntegerv(GL_CURRENT_PROGRAM, &m_program);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, &m_buffer);
        glGetIntegerv(GL_FRAMEBUFFER_BINDING, &m_fbo);
        glGetIntegerv(GL_VIEWPORT, m_view);
        glGetIntegerv(GL_ACTIVE_TEXTURE, &m_active);
        glActiveTexture(GL_TEXTURE0);
        glGetIntegerv(GL_TEXTURE_BINDING_2D, &m_texture);
        glGetIntegerv(GL_BLEND_SRC_RGB, &m_blend[0]);
        glGetIntegerv(GL_BLEND_DST_RGB, &m_blend[1]);
        glGetIntegerv(GL_BLEND_SRC_ALPHA, &m_blend[2]);
        glGetIntegerv(GL_BLEND_DST_ALPHA, &m_blend[3]);
        glGetIntegerv(GL_BLEND_EQUATION_RGB, &m_equation[0]);
        glGetIntegerv(GL_BLEND_EQUATION_ALPHA, &m_equation[1]);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, m_clear);
        glGetBooleanv(GL_COLOR_WRITEMASK, m_mask);
        for (int i = 0; i < 4; ++i) m_on[i] = glIsEnabled(caps[i]);
        glGetIntegerv(GL_MAX_VERTEX_ATTRIBS, &m_attrs);
        m_attrs = std::min(m_attrs, 8);
        for (GLint i = 0; i < m_attrs; ++i) {
            auto& a = m_attr[i];
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_ENABLED, &a.on);
            if (i) {
                if (a.on) glDisableVertexAttribArray(i);
                continue;
            }
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_SIZE, &a.size);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_TYPE, &a.type);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_NORMALIZED, &a.normalized);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_STRIDE, &a.stride);
            glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, &a.buffer);
            glGetVertexAttribPointerv(i, GL_VERTEX_ATTRIB_ARRAY_POINTER, &a.at);
        }
        for (GLenum cap : caps) glDisable(cap);
        glBlendEquation(GL_FUNC_ADD);
        glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
        glClearColor(0, 0, 0, 0);
        glEnableVertexAttribArray(0);
    }
    ~Saved() {
        const auto& a = m_attr[0];
        glBindBuffer(GL_ARRAY_BUFFER, a.buffer);
        glVertexAttribPointer(0, a.size, a.type, GLboolean(a.normalized), a.stride, a.at);
        for (GLint i = 0; i < m_attrs; ++i) m_attr[i].on ? glEnableVertexAttribArray(i) : glDisableVertexAttribArray(i);
        glBindBuffer(GL_ARRAY_BUFFER, m_buffer);
        for (int i = 0; i < 4; ++i) m_on[i] ? glEnable(caps[i]) : glDisable(caps[i]);
        glColorMask(m_mask[0], m_mask[1], m_mask[2], m_mask[3]);
        glClearColor(m_clear[0], m_clear[1], m_clear[2], m_clear[3]);
        glBlendEquationSeparate(m_equation[0], m_equation[1]);
        glBlendFuncSeparate(m_blend[0], m_blend[1], m_blend[2], m_blend[3]);
        glBindTexture(GL_TEXTURE_2D, m_texture);
        glActiveTexture(m_active);
        glViewport(m_view[0], m_view[1], m_view[2], m_view[3]);
        glBindFramebuffer(GL_FRAMEBUFFER, m_fbo);
        glUseProgram(m_program);
    }
};

// As CurveText.java writes them.
struct Job { float glyph, xx, xy, yx, yy, x, y, left, top, width, height; };
struct Placed { const Job* job; int x, y; };

void draw(const Canvas& c, const std::vector<Placed>& placed, GLuint fbo, int width, int height) {
    const float size = float(c.size);
    glBindFramebuffer(GL_FRAMEBUFFER, c.fbo);
    glViewport(0, 0, c.size, c.size);
    glClear(GL_COLOR_BUFFER_BIT);
    glUseProgram(curves.program);
    // One call for all glyphs: that costs far less than to have the GPU move each to its place.
    static std::vector<Point> moved;
    size_t total = 0;
    for (const Placed& p : placed) total += size_t(glyphs[size_t(p.job->glyph)].count);
    moved.resize(total);
    Point* to = moved.data();
    const float s = 2.0f * float(samples) / size;
    for (const Placed& p : placed) {
        const Job& j = *p.job;
        const float xx = j.xx * s, xy = j.xy * s, yx = j.yx * s, yy = j.yy * s,
                    x = (j.x * float(samples) + float(p.x)) * 2 / size - 1, y = (j.y * float(samples) + float(p.y)) * 2 / size - 1;
        const Glyph& g = glyphs[size_t(j.glyph)];
        for (const Point *q = points.data() + g.first, *end = q + g.count; q != end; ++q)
            *to++ = {q->x * xx + q->y * xy + x, q->x * yx + q->y * yy + y, q->u, q->v};
    }
    glBindBuffer(GL_ARRAY_BUFFER, buffer);
    glBufferData(GL_ARRAY_BUFFER, GLsizeiptr(total * sizeof(Point)), moved.data(), GL_STREAM_DRAW);
    glVertexAttribPointer(0, 4, GL_FLOAT, GL_FALSE, sizeof(Point), nullptr);
    // Triangles do not overlap, but each has a part of a fragment that a curve ends in.
    glEnable(GL_BLEND);
    glBlendFunc(GL_ONE, GL_ONE);
    glDrawArrays(GL_TRIANGLES, 0, GLsizei(total));
    glDisable(GL_BLEND);

    static std::vector<Point> quads;
    quads.clear();
    for (const Placed& p : placed) {
        const Job& j = *p.job;
        const float x0 = j.left * 2 / float(width) - 1, y0 = j.top * 2 / float(height) - 1,
                    x1 = (j.left + j.width) * 2 / float(width) - 1, y1 = (j.top + j.height) * 2 / float(height) - 1,
                    u0 = float(p.x) / size, v0 = float(p.y) / size,
                    u1 = u0 + j.width * float(samples) / size, v1 = v0 + j.height * float(samples) / size;
        const Point a{x0, y0, u0, v0}, b{x1, y0, u1, v0}, c1{x0, y1, u0, v1}, d{x1, y1, u1, v1};
        for (const Point& q : {a, b, c1, c1, b, d}) quads.push_back(q);
    }
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glViewport(0, 0, width, height);
    glUseProgram(smooth.program);
    glBindTexture(GL_TEXTURE_2D, c.texture);
    glUniform1i(smooth.a, 0);
    glUniform1f(smooth.b, float(samples) / 4 / size);
    glBufferData(GL_ARRAY_BUFFER, GLsizeiptr(quads.size() * sizeof(Point)), quads.data(), GL_STREAM_DRAW);
    glVertexAttribPointer(0, 4, GL_FLOAT, GL_FALSE, sizeof(Point), nullptr);
    glDrawArrays(GL_TRIANGLES, 0, GLsizei(quads.size()));
}

// Rows of cells. Returns how many of the jobs fit.
size_t place(const std::vector<Job>& jobs, size_t from, int size, std::vector<Placed>& placed) {
    int x = 0, y = 0, row = 0;
    size_t i = from;
    placed.clear();
    for (; i < jobs.size(); ++i) {
        const int w = int(jobs[i].width) * samples, h = int(jobs[i].height) * samples;
        if (x + w > size) x = 0, y += row, row = 0;
        if (x + w > size || y + h > size) break;
        placed.push_back({&jobs[i], x, y});
        x += w, row = std::max(row, h);
    }
    return i - from;
}

}  // namespace

extern "C" {

// An outline: the segments as of java.awt.geom.PathIterator. Returns its number, or -1 if it cannot be done.
JNIEXPORT jint JNICALL Java_com_sun_prism_es2_CurveText_nOutline(JNIEnv* env, jclass, jbyteArray jsegments, jint count, jfloatArray jcoords) {
    std::vector<jbyte> segments(size_t(count), 0);
    std::vector<jfloat> c(size_t(env->GetArrayLength(jcoords)), 0.0f);
    env->GetByteArrayRegion(jsegments, 0, count, segments.data());
    env->GetFloatArrayRegion(jcoords, 0, jsize(c.size()), c.data());
    const size_t first = points.size();
    try {
        OutlineShape shape;
        shape.setIsQuadraticNurbs();
        const float* p = c.data();
        float x = 0, y = 0, startx = 0, starty = 0;
        double area = 0;  // by the outline, to check the triangles with
        auto edge = [&](float x1, float y1) { area += double(x) * y1 - double(x1) * y, x = x1, y = y1; };
        auto quad = [&](float cx, float cy, float x1, float y1) {
            // The part between a curve and its chord is two thirds of the triangle.
            area += 2.0 / 3 * ((double(cx) - x) * (double(y1) - y) - (double(x1) - x) * (double(cy) - y)) ;
            edge(x1, y1);
        };
        // A contour, and whether each of its points is on it. Fonts have some of a point or two, that show nothing.
        struct Corner { float x, y; bool on; };
        std::vector<Corner> contour;
        auto close = [&] {
            edge(startx, starty);
            // Closed here, for closePath() gives the list of points one of its own to add, which is lost if the list grows.
            if (!contour.empty() && (!contour.back().on || contour.back().x != startx || contour.back().y != starty))
                contour.push_back({startx, starty, true});
            if (contour.size() > 3) {
                shape.moveTo(contour[0].x, contour[0].y, 0);
                for (size_t k = 1; k < contour.size(); ++k) {
                    const Corner& c1 = contour[k];
                    if (c1.on) {
                        shape.lineTo(c1.x, c1.y, 0);
                    } else {
                        const Corner& c2 = contour[++k];
                        shape.quadTo(c1.x, c1.y, 0, c2.x, c2.y, 0);
                    }
                }
                shape.closePath();
            }
            contour.clear();
        };
        for (jbyte s : segments) switch (s) {
            case 0:
                close();
                startx = x = p[0], starty = y = p[1], p += 2;
                contour.push_back({x, y, true});
                break;
            case 1:
                if (p[0] != x || p[1] != y) contour.push_back({p[0], p[1], true}), edge(p[0], p[1]);
                p += 2;
                break;
            case 2:
                contour.push_back({p[0], p[1], false}), contour.push_back({p[2], p[3], true});
                quad(p[0], p[1], p[2], p[3]);
                p += 4;
                break;
            case 3: {
                // Four quadratic curves are as good as the cubic one at any size of text.
                const float x0 = x, y0 = y;
                auto at = [](float a, float b, float d, float e, float t) {
                    const float u = 1 - t;
                    return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * d + t * t * t * e;
                };
                auto slope = [](float a, float b, float d, float e, float t) {
                    const float u = 1 - t;
                    return 3 * u * u * (b - a) + 6 * u * t * (d - b) + 3 * t * t * (e - d);
                };
                constexpr int parts = 4;
                for (int k = 0; k < parts; ++k) {
                    const float t0 = float(k) / parts, t1 = float(k + 1) / parts, h = t1 - t0;
                    const float ax = at(x0, p[0], p[2], p[4], t0), ay = at(y0, p[1], p[3], p[5], t0);
                    const float bx = k + 1 == parts ? p[4] : at(x0, p[0], p[2], p[4], t1),
                                by = k + 1 == parts ? p[5] : at(y0, p[1], p[3], p[5], t1);
                    // The control point that fits both ends' slopes best.
                    const float cx = (ax + bx) / 2 + h * (slope(x0, p[0], p[2], p[4], t0) - slope(x0, p[0], p[2], p[4], t1)) / 4,
                                cy = (ay + by) / 2 + h * (slope(y0, p[1], p[3], p[5], t0) - slope(y0, p[1], p[3], p[5], t1)) / 4;
                    contour.push_back({cx, cy, false}), contour.push_back({bx, by, true});
                    quad(cx, cy, bx, by);
                }
                p += 6;
                break;
            }
            default: close(); break;
        }
        close();
        double covered = 0;
        for (const auto& t : shape.getTriangles()) {
            auto& v = t->vertices();
            const auto a = v[0].coord(), b = v[1].coord(), d = v[2].coord();
            const double size = std::abs((double(b.x) - a.x) * (double(d.y) - a.y) - (double(d.x) - a.x) * (double(b.y) - a.y));
            if (size == 0) continue;
            const float side = v[0].texCoord().y + v[1].texCoord().y + v[2].texCoord().y;
            covered += side == 0 ? size : side > 0 ? size * 2 / 3 : size / 3;
            for (auto& q : v) points.push_back({q.coord().x, q.coord().y, q.texCoord().x, q.texCoord().y});
        }
        // Contours that overlap or cross are not for these triangles.
        if (std::abs(covered - std::abs(area)) > 0.01 * std::abs(area) + 1e-5) {
            points.resize(first);
            return -1;
        }
    } catch (const std::exception&) {
        points.resize(first);
        return -1;
    }
    glyphs.push_back({GLint(first), GLsizei(points.size() - first)});
    return jint(glyphs.size() - 1);
}

JNIEXPORT jboolean JNICALL Java_com_sun_prism_es2_CurveText_nPrepare(JNIEnv*, jclass, jint wanted) {
    samples = wanted == 2 ? 2 : 4;
    Saved saved;
    return prepare() && prepare(canvases[0]) && prepare(canvases[1]);
}

// Draws them into the texture of that framebuffer, with Prism's context current.
JNIEXPORT jboolean JNICALL Java_com_sun_prism_es2_CurveText_nDraw(JNIEnv* env, jclass, jint fbo, jint width, jint height,
                                                                  jfloatArray jjobs, jint count) {
    static std::vector<Job> jobs;
    static std::vector<Placed> placed;
    jobs.resize(size_t(count));
    env->GetFloatArrayRegion(jjobs, 0, count * jsize(sizeof(Job) / sizeof(float)), &jobs[0].glyph);
    Saved saved;
    if (!prepare()) return JNI_FALSE;
    for (size_t done = 0; done < jobs.size(); ) {
        size_t n = 0;
        // The smallest that has room for all, or else the first that has for some.
        for (Canvas& c : canvases) {
            n = place(jobs, done, c.size, placed);
            if (!n || (done + n < jobs.size() && c.size < 1024)) continue;
            if (!prepare(c)) return JNI_FALSE;
            draw(c, placed, GLuint(fbo), width, height);
            break;
        }
        if (!n) return JNI_FALSE;
        done += n;
    }
    return JNI_TRUE;
}

}  // extern "C"
