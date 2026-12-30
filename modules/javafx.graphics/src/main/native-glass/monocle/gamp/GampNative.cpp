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

// The native side of GampNative.java: gamp's window and GL context for Monocle.

#include <jni.h>

#include <dlfcn.h>

#include <algorithm>
#include <atomic>
#include <cstring>
#include <deque>
#include <string>

#include <SDL2/SDL.h>

#include <gamp/Gamp.hpp>
#include <gamp/render/gl/GLCapabilities.hpp>
#include <gamp/render/gl/GLContext.hpp>

using namespace gamp::wt;
using namespace gamp::wt::event;
using namespace gamp::render;
using namespace gamp::render::gl;

namespace {

// As in GampNative.java.
enum : jint { MOUSE_MOVE = 1, MOUSE_PRESS, MOUSE_RELEASE, WHEEL, KEY_PRESS, KEY_RELEASE, CLOSED, FOCUS, TOUCH_DOWN, TOUCH_MOVE, TOUCH_UP, TYPED, RESIZED, REPAINT };
struct Event { jint type, a, b, c; };

std::deque<Event> events;  // only the thread of the window uses it
WindowSRef window;
GLContextSRef context;

// On a console SDL makes another surface after each change of the window, and that only in the next swap: what was
// drawn for it is lost. Then all has to be drawn again. The swaps are another thread's than the changes and events.
std::atomic_bool changed = false, lost = false;

void window_changed() {
    const char* driver = SDL_GetCurrentVideoDriver();
    if (driver && !strcmp(driver, "KMSDRM")) changed = true;
}

SDL_Window* sdl_window() {
    return window && window->isValid() ? reinterpret_cast<SDL_Window*>(window->windowHandle()) : nullptr;
}

void add(jint type, jint a = 0, jint b = 0, jint c = 0) {
    // Of moves in a row the last tells all, and of sizes.
    if ((type == MOUSE_MOVE || type == RESIZED || type == REPAINT) && !events.empty() && events.back().type == type) events.pop_back();
    events.push_back({type, a, b, c});
}

class Pointer : public PointerListener {
    static void pointer(jint type, const PointerEvent& e) {
        const WindowSRef w = e.source().lock();
        if (!w) return;
        // JavaFX counts from the top.
        const int y = w->isPointerBLOriented() ? w->surfaceSize().y - 1 - e.position().y : e.position().y;
        add(type, e.position().x, y, jint(e.button()));
    }
    void pointerPressed(PointerEvent& e) override { pointer(MOUSE_PRESS, e); }
    void pointerReleased(PointerEvent& e) override { pointer(MOUSE_RELEASE, e); }
    void pointerMoved(PointerEvent& e) override { pointer(MOUSE_MOVE, e); }
    void pointerDragged(PointerEvent& e) override { pointer(MOUSE_MOVE, e); }
    void pointerWheelMoved(PointerEvent& e) override {
        const float turned = e.rotation().y != 0 ? e.rotation().y : e.rotation().x;
        if (turned != 0) add(WHEEL, 0, 0, turned > 0 ? 1 : -1);
    }
};

class Keys : public KeyListener {
    void keyPressed(KeyEvent& e, const KeyboardTracker&) override { add(KEY_PRESS, jint(e.keySym())); }
    void keyReleased(KeyEvent& e, const KeyboardTracker&) override { add(KEY_RELEASE, jint(e.keySym())); }
};

class Win : public WindowListener {
    void windowDestroyNotify(WindowEvent&) override { add(CLOSED); }
    void windowFocusChanged(WindowEvent&, bool focused) override { add(FOCUS, focused); }
};

// What gamp has no events for yet: fingers, the text that keys give with the layout of the user, and
// a size that the program itself gave the window.
int others(void*, SDL_Event* e) {
    switch (e->type) {
        case SDL_FINGERDOWN: case SDL_FINGERMOTION: case SDL_FINGERUP:
            if (window) {
                const jau::math::Vec2i size = window->surfaceSize();
                add(e->type == SDL_FINGERDOWN ? TOUCH_DOWN : e->type == SDL_FINGERUP ? TOUCH_UP : TOUCH_MOVE,
                    jint(e->tfinger.x * float(size.x)), jint(e->tfinger.y * float(size.y)), jint(e->tfinger.fingerId & 0x7fffffff));
            }
            break;
        case SDL_WINDOWEVENT:
            if (e->window.event == SDL_WINDOWEVENT_SIZE_CHANGED && sdl_window() && e->window.windowID == SDL_GetWindowID(sdl_window())) {
                int width, height;
                SDL_GL_GetDrawableSize(sdl_window(), &width, &height);
                window->setSurfaceSize({width, height});
                add(RESIZED, width, height);
            }
            // As when the console is seen again: what was drawn meanwhile was not shown.
            if (e->window.event == SDL_WINDOWEVENT_EXPOSED) add(REPAINT);
            break;
        case SDL_TEXTINPUT:
            for (const unsigned char* s = reinterpret_cast<const unsigned char*>(e->text.text); *s; ) {
                const int more = *s >= 0xf0 ? 3 : *s >= 0xe0 ? 2 : *s >= 0xc0 ? 1 : 0;
                unsigned c = more == 3 ? *s & 7 : more == 2 ? *s & 15 : more == 1 ? *s & 31 : *s;
                ++s;
                for (int k = 0; k < more && *s; ++k, ++s) c = c << 6 | (*s & 63);
                if (c < 0x10000) add(TYPED, jint(c));
                else add(TYPED, jint(0xd800 + ((c - 0x10000) >> 10))), add(TYPED, jint(0xdc00 + ((c - 0x10000) & 0x3ff)));
            }
            break;
        default: break;
    }
    return 1;
}

// The application closes its windows, and then this one. gamp would destroy it at once, while JavaFX draws.
int filter(void*, SDL_Event* e) {
    if (e->type == SDL_QUIT || (e->type == SDL_WINDOWEVENT && e->window.event == SDL_WINDOWEVENT_CLOSE)) {
        if (events.empty() || events.back().type != CLOSED) add(CLOSED);
        return 0;
    }
    return others(nullptr, e);
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_com_sun_glass_ui_monocle_GampNative_open(JNIEnv* env, jclass, jstring jtitle, jintArray jsize,
                                                                        jboolean fullscreen) {
    // A finger is not a mouse as well: JavaFX makes that itself.
    SDL_SetHint(SDL_HINT_TOUCH_MOUSE_EVENTS, "0");
    SDL_SetHint(SDL_HINT_VIDEO_MINIMIZE_ON_FOCUS_LOSS, "0");
    // The process and its signals are Java's.
    SDL_SetHint(SDL_HINT_NO_SIGNAL_HANDLERS, "1");
    if (!gamp::init_gfx_subsystem("java")) return env->NewStringUTF(SDL_GetError());
    jint size[2];
    env->GetIntArrayRegion(jsize, 0, 2, size);
    if (size[0] <= 0 || size[1] <= 0) {
        SDL_DisplayMode mode;
        if (SDL_GetDesktopDisplayMode(0, &mode) != 0) return env->NewStringUTF(SDL_GetError());
        size[0] = mode.w, size[1] = mode.h;
    }
    GLCapabilities caps;
    caps.depthBits() = 24;
    caps.alphaBits() = 0;
    const char* title = env->GetStringUTFChars(jtitle, nullptr);
    window = Window::create(title, size[0], size[1], caps);
    env->ReleaseStringUTFChars(jtitle, title);
    if (!window) return env->NewStringUTF(SDL_GetError());
    SDL_Window* const sdl = reinterpret_cast<SDL_Window*>(window->windowHandle());
    if (fullscreen) SDL_SetWindowFullscreen(sdl, SDL_WINDOW_FULLSCREEN_DESKTOP);
    context = GLContext::create(window, GLProfile(GLProfile::GLES2), RenderContextFlags::none);
    if (!context) {
        window->dispose(gamp::getElapsedMonotonicTime());
        window = nullptr;
        return env->NewStringUTF("no GL ES context");
    }
    window->setSwapInterval(1);
    SDL_GL_GetDrawableSize(sdl, &size[0], &size[1]);
    window->setSurfaceSize({size[0], size[1]});
    env->SetIntArrayRegion(jsize, 0, 2, size);
    window->addPointerListener(std::make_shared<Pointer>());
    window->addKeyListener(std::make_shared<Keys>());
    window->addWindowListener(std::make_shared<Win>());
    SDL_SetEventFilter(filter, nullptr);
    SDL_StartTextInput();
    window_changed();
    // It is for the thread that renders.
    context->releaseContext();
    return nullptr;
}

JNIEXPORT jint JNICALL Java_com_sun_glass_ui_monocle_GampNative_waitEvents(JNIEnv* env, jclass, jintArray into, jint milliseconds) {
    if (events.empty()) {
        // Without a desktop SDL cannot wait, and asks every millisecond instead: too often for a small computer.
        static const bool waits = [] {
            const char* driver = SDL_GetCurrentVideoDriver();
            return driver && (!strcmp(driver, "x11") || !strcmp(driver, "wayland"));
        }();
        if (waits) SDL_WaitEventTimeout(nullptr, milliseconds);
        else SDL_Delay(Uint32(std::min(milliseconds, 8)));
        gamp::handle_events();
    }
    if (lost.exchange(false)) add(REPAINT);
    const jint fields = 4, room = env->GetArrayLength(into) / fields;
    jint n = 0;
    for (; n < room && !events.empty(); ++n, events.pop_front())
        env->SetIntArrayRegion(into, n * fields, fields, &events.front().type);
    return n;
}

JNIEXPORT void JNICALL Java_com_sun_glass_ui_monocle_GampNative_showCursor(JNIEnv*, jclass, jboolean visible) {
    SDL_ShowCursor(visible ? SDL_ENABLE : SDL_DISABLE);
}

JNIEXPORT void JNICALL Java_com_sun_glass_ui_monocle_GampNative_setSize(JNIEnv*, jclass, jint width, jint height) {
    SDL_Window* const w = sdl_window();
    int was_width, was_height;
    if (!w) return;
    SDL_GetWindowSize(w, &was_width, &was_height);
    if (was_width == width && was_height == height) return;
    SDL_SetWindowSize(w, width, height);
    SDL_SetWindowPosition(w, SDL_WINDOWPOS_CENTERED, SDL_WINDOWPOS_CENTERED);
    window_changed();
}

JNIEXPORT void JNICALL Java_com_sun_glass_ui_monocle_GampNative_setTitle(JNIEnv* env, jclass, jstring jtitle) {
    if (!sdl_window() || !jtitle) return;
    const char* title = env->GetStringUTFChars(jtitle, nullptr);
    SDL_SetWindowTitle(sdl_window(), title);
    env->ReleaseStringUTFChars(jtitle, title);
}

// As in GampNative.java.
JNIEXPORT void JNICALL Java_com_sun_glass_ui_monocle_GampNative_setState(JNIEnv*, jclass, jint state) {
    SDL_Window* const w = sdl_window();
    if (!w) return;
    switch (state) {
        case 0:
            SDL_SetWindowFullscreen(w, 0);
            SDL_RestoreWindow(w);
            break;
        case 1: SDL_MaximizeWindow(w); break;
        case 2: SDL_SetWindowFullscreen(w, SDL_WINDOW_FULLSCREEN_DESKTOP); break;
        case 3: SDL_SetWindowResizable(w, SDL_FALSE); break;
        case 4: SDL_SetWindowResizable(w, SDL_TRUE); break;
        default: break;
    }
    window_changed();
}

JNIEXPORT void JNICALL Java_com_sun_glass_ui_monocle_GampNative_close(JNIEnv*, jclass) {
    SDL_SetEventFilter(nullptr, nullptr);
    // The thread that renders may still be at it, and uses the context when it ends. So the window goes,
    // but what it has stays until the process ends.
    if (window && window->isValid()) SDL_HideWindow(reinterpret_cast<SDL_Window*>(window->windowHandle()));
}

JNIEXPORT jboolean JNICALL Java_com_sun_glass_ui_monocle_GampNative_makeCurrent(JNIEnv*, jclass, jboolean current) {
    if (!window || !window->isValid()) return JNI_FALSE;
    if (!current) {
        context->releaseContext();
        return JNI_TRUE;
    }
    return context->makeCurrent(window);
}

JNIEXPORT jboolean JNICALL Java_com_sun_glass_ui_monocle_GampNative_swapBuffers(JNIEnv*, jclass) {
    const bool was_changed = changed.exchange(false);
    if (!window || !window->isValid()) return false;
    const bool shown = window->surfaceSwap();
    // Not shown is what another console hides. All is drawn again when this one is back.
    if (was_changed) (shown ? lost : changed) = true;
    return true;
}

JNIEXPORT jlong JNICALL Java_com_sun_glass_ui_monocle_GampNative_glLibrary(JNIEnv*, jclass) {
    void* gl = dlopen("libGLESv2.so.2", RTLD_LAZY | RTLD_GLOBAL);
    return jlong(reinterpret_cast<intptr_t>(gl));
}

}  // extern "C"
