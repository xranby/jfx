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

// What OpenJFX's native code finds in a page besides gamp's web/ftlc_web.cpp: OpenGL ES's functions by name, and sound.
#include <jni.h>

#include <GLES2/gl2.h>
#include <GLES3/gl3.h>
#include <SDL2/SDL.h>

#include <algorithm>
#include <cstring>
#include <vector>

extern "C" void* get_dlsym(void*, const char* name, int) {
    static const struct { const char* name; void* f; } all[] = {
#define GL(f) {#f, reinterpret_cast<void*>(f)}
        GL(glActiveTexture), GL(glAttachShader), GL(glBindAttribLocation), GL(glBindFramebuffer), GL(glBindRenderbuffer),
        GL(glCheckFramebufferStatus), GL(glCreateProgram), GL(glCreateShader), GL(glCompileShader), GL(glDeleteBuffers),
        GL(glDeleteFramebuffers), GL(glDeleteProgram), GL(glDeleteRenderbuffers), GL(glDeleteShader), GL(glDetachShader),
        GL(glDisableVertexAttribArray), GL(glEnableVertexAttribArray), GL(glFramebufferRenderbuffer), GL(glFramebufferTexture2D),
        GL(glGenFramebuffers), GL(glGenRenderbuffers), GL(glGetProgramiv), GL(glGetShaderiv), GL(glGetUniformLocation),
        GL(glLinkProgram), GL(glRenderbufferStorage), GL(glShaderSource), GL(glUniform1f), GL(glUniform2f), GL(glUniform3f),
        GL(glUniform4f), GL(glUniform4fv), GL(glUniform1i), GL(glUniform2i), GL(glUniform3i), GL(glUniform4i), GL(glUniform4iv), GL(glUniformMatrix4fv), GL(glUseProgram),
        GL(glValidateProgram), GL(glVertexAttribPointer), GL(glGenBuffers), GL(glBindBuffer), GL(glBufferData), GL(glBufferSubData),
        GL(glGetShaderInfoLog), GL(glGetProgramInfoLog),
#undef GL
    };
    for (const auto& g : all) if (!std::strcmp(g.name, name)) return g.f;
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL Java_com_sun_javafx_application_HostServicesDelegate_open0(JNIEnv* env, jclass, jstring jaddress) {
    const char* address = env->GetStringUTFChars(jaddress, nullptr);
    SDL_OpenURL(address);
    env->ReleaseStringUTFChars(jaddress, address);
}

// A line of sound: what Java wrote and the page has not played
namespace {
std::vector<Sint16> ring;
size_t from = 0, filled = 0;
SDL_AudioDeviceID device = 0;
void play(void*, Uint8* to, int bytes) {
    Sint16* s = reinterpret_cast<Sint16*>(to);
    for (int n = bytes / 2; n-- > 0; ) {
        if (filled) *s++ = ring[from], from = (from + 1) % ring.size(), --filled;
        else *s++ = 0;
    }
}
}  // namespace

extern "C" {
JNIEXPORT jboolean JNICALL Java_javax_sound_sampled_SourceDataLine_open0(JNIEnv*, jclass, jint rate, jint bytes) {
    ring.assign(size_t(std::max(bytes, 16384)) / 2, 0);
    SDL_AudioSpec want{}, have{};
    want.freq = rate, want.format = AUDIO_S16SYS, want.channels = 2, want.samples = 2048, want.callback = play;
    device = SDL_OpenAudioDevice(nullptr, 0, &want, &have, 0);
    return device != 0;
}
JNIEXPORT jint JNICALL Java_javax_sound_sampled_SourceDataLine_room0(JNIEnv*, jclass) { return jint((ring.size() - filled) * 2); }
JNIEXPORT void JNICALL Java_javax_sound_sampled_SourceDataLine_pause0(JNIEnv*, jclass, jboolean on) { SDL_PauseAudioDevice(device, on); }
JNIEXPORT void JNICALL Java_javax_sound_sampled_SourceDataLine_flush0(JNIEnv*, jclass) { filled = 0; }
JNIEXPORT void JNICALL Java_javax_sound_sampled_SourceDataLine_write0(JNIEnv* env, jclass, jbyteArray b, jint off, jint n) {
    std::vector<Sint16> s(size_t(n) / 2);
    env->GetByteArrayRegion(b, off, n, reinterpret_cast<jbyte*>(s.data()));
    for (const Sint16 v : s) if (filled < ring.size()) ring[(from + filled++) % ring.size()] = v;
}
}  // extern "C"
