"""Run the app shader against tiny textures on Mesa EGL (no device needed)."""
import os
import re
from pathlib import Path
from ctypes import (
    CDLL, CFUNCTYPE, byref, c_char_p, c_float, c_int, c_ubyte, c_void_p
)

os.environ.setdefault("EGL_PLATFORM", "surfaceless")
egl = CDLL("libEGL.so.1")
egl.eglGetProcAddress.restype = c_void_p
P, I, F = c_void_p, c_int, c_float


def fn(name, result, *params):
    address = egl.eglGetProcAddress(name.encode())
    assert address, name
    return CFUNCTYPE(result, *params)(address)


def ints(*args):
    return (I * len(args))(*args)


display = fn("eglGetDisplay", P, P)(None)
assert fn("eglInitialize", I, P, P, P)(display, None, None)
config, count = P(), I()
attributes = ints(0x3033, 1, 0x3040, 4, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3038)
assert fn("eglChooseConfig", I, P, P, P, I, P)(display, attributes, byref(config), 1, byref(count))
assert count.value
surface = fn("eglCreatePbufferSurface", P, P, P, P)(display, config, ints(0x3057, 2, 0x3056, 2, 0x3038))
context = fn("eglCreateContext", P, P, P, P, P)(display, config, None, ints(0x3098, 2, 0x3038))
assert fn("eglMakeCurrent", I, P, P, P, P)(display, surface, surface, context)
source = next(Path("app/src/main").rglob("StereoRenderer.kt")).read_text()
program = fn("glCreateProgram", I)()
for kind, code in zip((0x8B31, 0x8B30), re.findall('"""(.*?)"""', source, re.S), strict=True):
    shader = fn("glCreateShader", I, I)(kind)
    fn("glShaderSource", None, I, I, P, P)(shader, 1, byref(c_char_p(code.encode())), None)
    fn("glCompileShader", None, I)(shader)
    status = I()
    fn("glGetShaderiv", None, I, I, P)(shader, 0x8B81, byref(status))
    if not status.value:
        log = (c_ubyte * 4096)()
        fn("glGetShaderInfoLog", None, I, I, P, P)(shader, 4096, None, log)
        raise ValueError(bytes(log).rstrip(b"\0"))
    fn("glAttachShader", None, I, I)(program, shader)
fn("glLinkProgram", None, I)(program)
fn("glUseProgram", None, I)(program)
pos = fn("glGetAttribLocation", I, I, c_char_p)(program, b"pos")
vertices = (F * 8)(-1, -1, 1, -1, -1, 1, 1, 1)
fn("glVertexAttribPointer", None, I, I, I, I, I, P)(pos, 2, 0x1406, 0, 0, vertices)
fn("glEnableVertexAttribArray", None, I)(pos)


def loc(name):
    index = fn("glGetUniformLocation", I, I, c_char_p)(program, name.encode())
    assert index >= 0, name
    return index


fn("glUniform3f", None, I, F, F, F)(loc("adjust"), 0, 1, 1)
fn("glUniform2f", None, I, F, F)(loc("halfPixel"), .25, .25)
for param in (0x2800, 0x2801):
    fn("glTexParameteri", None, I, I, I)(0x0DE1, param, 0x2601)
left, right = [240, 80, 40, 255], [20, 160, 220, 255]
for horizontal in (0, 1):
    pixels = (c_ubyte * 16)(*((left + right) * 2 if horizontal else right * 2 + left * 2))
    fn("glTexImage2D", None, I, I, I, I, I, I, I, I, P)(0x0DE1, 0, 0x1908, 2, 2, 0, 0x1908, 0x1401, pixels)
    for mode, glasses, swap, algorithm, expected in [
        (0, 0, 0, 1, [240, 160, 220]), (0, 0, 1, 1, [20, 80, 40]),
        (0, 1, 0, 1, [20, 80, 220]), (0, 2, 0, 1, [240, 80, 220]),
        (1, 0, 0, 1, left[:3]), (2, 0, 0, 1, right[:3]),
        (0, 0, 0, 0, [167, 124, 235]),  # Dubois, SMPTE 170M
        (0, 0, 0, 2, [111, 160, 220]),
        (0, 0, 0, 3, [111, 135, 135]),
    ]:
        for name, value in dict(mode=mode, glasses=glasses, reverseEyes=swap,
                                horizontal=horizontal, algorithm=algorithm).items():
            fn("glUniform1i", None, I, I)(loc(name), value)
        fn("glDrawArrays", None, I, I, I)(5, 0, 4)
        result = (c_ubyte * 16)()
        fn("glReadPixels", None, I, I, I, I, I, I, P)(0, 0, 2, 2, 0x1908, 0x1401, result)
        assert not fn("glGetError", I)()
        for i in range(0, 16, 4):
            actual = result[i:i+3]
            assert all(abs(a-b) <= 1 for a, b in zip(actual, expected)), (actual, expected)
print("Passed 18 stereo shader checks")
