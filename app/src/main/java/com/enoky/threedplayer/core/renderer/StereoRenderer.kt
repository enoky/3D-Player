package com.enoky.threedplayer

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class StereoRenderer(private val layout: StereoLayout) : GlEffect {
    @Volatile var settings = StereoSettings(layout = layout)

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram =
        try {
            Program(useHdr)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }

    private inner class Program(private val hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
        private val offsets = FloatArray(2)
        private val color = FloatArray(3)
        private val gl =
            GlProgram(VERTEX, FRAGMENT).apply {
                setBufferAttribute("pos", floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), 2)
            }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            gl.setFloatsUniform("halfPixel", floatArrayOf(.5f / inputWidth, .5f / inputHeight))
            val (w, h) = layout.size(inputWidth, inputHeight)
            return if (hdr) Size(inputWidth, inputHeight) else Size(w, h)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val s = settings
            try {
                gl.use()
                gl.setSamplerTexIdUniform("frame", inputTexId, 0)
                gl.setIntUniform("horizontal", if (layout.horizontal) 1 else 0)
                gl.setIntUniform("mode", if (hdr) 3 else s.mode.ordinal)
                gl.setIntUniform("glasses", s.glasses.ordinal)
                gl.setIntUniform("algorithm", s.algorithm.ordinal)
                gl.setIntUniform("reverseEyes", if (s.swap) 1 else 0)
                offsets[0] = s.convergence / 200f
                offsets[1] = s.vertical / 200f
                gl.setFloatsUniform("offsetUV", offsets)
                color[0] = s.brightness
                color[1] = s.contrast
                color[2] = s.saturation
                gl.setFloatsUniform("adjust", color)
                gl.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }

        override fun release() {
            super.release()
            try {
                gl.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }
}

internal const val VERTEX =
    """
attribute vec2 pos;
varying vec2 uv;
void main() {
    gl_Position = vec4(pos,0.,1.);
    uv = pos*.5+.5;
}
"""

internal const val FRAGMENT =
    """
precision highp float;
varying vec2 uv;
uniform sampler2D frame;
uniform vec2 halfPixel, offsetUV;
uniform vec3 adjust;
uniform int horizontal, mode, glasses, algorithm, reverseEyes;

vec3 eye(vec2 p, bool first) {
    vec2 extent = horizontal==1 ? vec2(.5,1.) : vec2(1.,.5);
    vec2 origin = horizontal==1 ? vec2(first ? 0. : .5,0.) : vec2(0.,first ? .5 : 0.);
    return texture2D(frame, origin + clamp(p*extent,halfPixel,extent-halfPixel)).rgb;
}
float luma(vec3 c) { return dot(c,vec3(.2126,.7152,.0722)); }
// Media3 1.7 default SDR working space uses the SMPTE 170M transfer curve.
vec3 linearize(vec3 c) {
    return mix(c/4.5,pow((c+.099)/1.099,vec3(1./.45)),step(vec3(.081),c));
}
vec3 encode(vec3 c) {
    return mix(c*4.5,1.099*pow(c,vec3(.45))-.099,step(vec3(.018),c));
}
vec3 combine(vec3 l,vec3 r) {
    if (mode==1) return l;
    if (mode==2) return r;
    if (algorithm==0) {
        mat3 left = mat3(.4561,-.0401,-.0152, .5005,-.0378,-.0206, .1764,-.0158,-.0055);
        mat3 right = mat3(-.0435,.3785,-.0722, -.0879,.7336,-.1130, -.0016,-.0185,1.2264);
        return encode(clamp(left*linearize(l)+right*linearize(r),0.,1.));
    }
    if (algorithm>=2) l=vec3(luma(l));
    if (algorithm==3) r=vec3(luma(r));
    if (glasses==1) return vec3(r.r,l.g,r.b);
    if (glasses==2) return vec3(l.r,l.g,r.b);
    return vec3(l.r,r.g,r.b);
}
void main() {
    if (mode==3) { gl_FragColor=texture2D(frame,uv); return; }
    vec3 c=combine(eye(uv+offsetUV,reverseEyes==0),eye(uv-offsetUV,reverseEyes==1));
    c=mix(vec3(luma(c)),c,adjust.z);
    gl_FragColor=vec4(clamp((c-.5)*adjust.y+.5+adjust.x,0.,1.),1.);
}
"""
