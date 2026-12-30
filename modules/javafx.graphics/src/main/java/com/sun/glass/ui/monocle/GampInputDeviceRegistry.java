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

package com.sun.glass.ui.monocle;

import com.sun.glass.events.KeyEvent;
import com.sun.glass.events.MouseEvent;
import com.sun.glass.ui.Window;

/** Passes on what gamp says of the mouse, the keys and fingers. */
class GampInputDeviceRegistry extends InputDeviceRegistry {

    private record Device(boolean touch, boolean keyboard) implements InputDevice {
        @Override public boolean isTouch() { return touch; }
        @Override public boolean isMultiTouch() { return touch; }
        @Override public boolean isRelative() { return !touch && !keyboard; }
        @Override public boolean is5Way() { return keyboard; }
        @Override public boolean isFullKeyboard() { return keyboard; }
    }

    private final MouseState mouse = new MouseState();
    private final KeyState keys = new KeyState();
    private final TouchState touch = new TouchState();
    private boolean touched;
    private final GampPlatform platform;

    GampInputDeviceRegistry(GampPlatform platform, GampEventThread events, RunnableProcessor processor) {
        this.platform = platform;
        KeyInput.getInstance().setTyping();
        processor.invokeLater(() -> {
            devices.add(new Device(false, false));
            devices.add(new Device(false, true));
        });
        events.setListener((type, a, b, c) -> processor.invokeLater(() -> event(type, a, b, c)));
    }

    private void event(int type, int a, int b, int c) {
        switch (type) {
            case GampNative.MOUSE_MOVE, GampNative.MOUSE_PRESS, GampNative.MOUSE_RELEASE, GampNative.WHEEL -> {
                MouseInput input = MouseInput.getInstance();
                input.getState(mouse);
                if (type == GampNative.WHEEL) {
                    mouse.setWheel(c > 0 ? MouseState.WHEEL_UP : MouseState.WHEEL_DOWN);
                    input.setState(mouse, false);
                    mouse.setWheel(MouseState.WHEEL_NONE);
                    input.setState(mouse, false);
                    return;
                }
                mouse.setX(a);
                mouse.setY(b);
                int button = switch (c) {
                    case 1 -> MouseEvent.BUTTON_LEFT;
                    case 2 -> MouseEvent.BUTTON_OTHER;
                    case 3 -> MouseEvent.BUTTON_RIGHT;
                    case 4 -> MouseEvent.BUTTON_BACK;
                    case 5 -> MouseEvent.BUTTON_FORWARD;
                    default -> MouseEvent.BUTTON_NONE;
                };
                if (button != MouseEvent.BUTTON_NONE) {
                    if (type == GampNative.MOUSE_PRESS) mouse.pressButton(button);
                    if (type == GampNative.MOUSE_RELEASE) mouse.releaseButton(button);
                }
                input.setState(mouse, false);
            }
            case GampNative.KEY_PRESS, GampNative.KEY_RELEASE -> {
                int key = toGlass(a);
                if (key == KeyEvent.VK_UNDEFINED) return;
                KeyInput input = KeyInput.getInstance();
                input.getState(keys);
                if (type == GampNative.KEY_PRESS) keys.pressKey(key);
                else keys.releaseKey(key);
                input.setState(keys);
            }
            case GampNative.TYPED -> KeyInput.getInstance().typed((char) a);
            case GampNative.TOUCH_DOWN, GampNative.TOUCH_MOVE, GampNative.TOUCH_UP -> {
                if (!touched) {
                    touched = true;
                    devices.add(new Device(true, false));
                }
                TouchInput input = TouchInput.getInstance();
                input.getState(touch);
                TouchState.Point point = touch.getPointForID(c);
                if (type == GampNative.TOUCH_UP) {
                    if (point != null) touch.removePointForID(c);
                } else {
                    if (point == null) {
                        point = new TouchState.Point();
                        point.id = c;
                        point.x = a;
                        point.y = b;
                        touch.addPoint(point);
                    }
                    point.x = a;
                    point.y = b;
                }
                input.setState(touch);
            }
            case GampNative.RESIZED -> platform.resized(a, b);
            case GampNative.REPAINT -> MonocleWindowManager.getInstance().repaintAll();
            case GampNative.CLOSED -> {
                for (Window window : Window.getWindowsClone()) {
                    if (window instanceof MonocleWindow w) w.notifyClose();
                }
            }
            default -> { }
        }
    }

    /** The key of JavaFX for one of gamp's, gamp::wt::event::VKeyCode. */
    static int toGlass(int key) {
        if ((key >= '0' && key <= '9') || (key >= 'A' && key <= 'Z')) return key;
        if (key >= 0x61 && key <= 0x6c) return KeyEvent.VK_F1 + key - 0x61;
        if (key >= 0x6d && key <= 0x78) return KeyEvent.VK_F13 + key - 0x6d;
        if (key >= 0x80 && key <= 0x89) return KeyEvent.VK_NUMPAD0 + key - 0x80;
        return switch (key) {
            case 0x02 -> KeyEvent.VK_HOME;
            case 0x03 -> KeyEvent.VK_END;
            case 0x05 -> KeyEvent.VK_PRINTSCREEN;
            case 0x08 -> KeyEvent.VK_BACKSPACE;
            case 0x09 -> KeyEvent.VK_TAB;
            case 0x0b -> KeyEvent.VK_PAGE_DOWN;
            case 0x0c -> KeyEvent.VK_CLEAR;
            case 0x0d -> KeyEvent.VK_ENTER;
            case 0x0f -> KeyEvent.VK_SHIFT;
            case 0x10 -> KeyEvent.VK_PAGE_UP;
            case 0x11 -> KeyEvent.VK_CONTROL;
            case 0x12 -> KeyEvent.VK_ALT;
            case 0x14 -> KeyEvent.VK_CAPS_LOCK;
            case 0x16 -> KeyEvent.VK_PAUSE;
            case 0x17 -> KeyEvent.VK_SCROLL_LOCK;
            case 0x1a -> KeyEvent.VK_INSERT;
            case 0x1b -> KeyEvent.VK_ESCAPE;
            case 0x20 -> KeyEvent.VK_SPACE;
            case 0x27 -> KeyEvent.VK_QUOTE;
            case 0x2c -> KeyEvent.VK_COMMA;
            case 0x2d -> KeyEvent.VK_MINUS;
            case 0x2e -> KeyEvent.VK_PERIOD;
            case 0x2f -> KeyEvent.VK_SLASH;
            case 0x3b -> KeyEvent.VK_SEMICOLON;
            case 0x3d -> KeyEvent.VK_EQUALS;
            case 0x5b -> KeyEvent.VK_OPEN_BRACKET;
            case 0x5c -> KeyEvent.VK_BACK_SLASH;
            case 0x5d -> KeyEvent.VK_CLOSE_BRACKET;
            case 0x60 -> KeyEvent.VK_BACK_QUOTE;
            case 0x8a -> KeyEvent.VK_DECIMAL;
            case 0x8b -> KeyEvent.VK_ADD;
            case 0x8c -> KeyEvent.VK_SUBTRACT;
            case 0x8d -> KeyEvent.VK_MULTIPLY;
            case 0x8e -> KeyEvent.VK_DIVIDE;
            case 0x93 -> KeyEvent.VK_DELETE;
            case 0x94 -> KeyEvent.VK_NUM_LOCK;
            case 0x95 -> KeyEvent.VK_LEFT;
            case 0x96 -> KeyEvent.VK_UP;
            case 0x97 -> KeyEvent.VK_RIGHT;
            case 0x98 -> KeyEvent.VK_DOWN;
            case 0x99 -> KeyEvent.VK_CONTEXT_MENU;
            case 0x9a, 0x9b -> KeyEvent.VK_WINDOWS;
            default -> KeyEvent.VK_UNDEFINED;
        };
    }
}
