package com.lumiere.vrcinema.cinema

import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.util.Log

object ShaderUtils {
    private const val TAG = "ShaderUtils"

    fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val info = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            Log.e(TAG, "Program link error: $info")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val info = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            Log.e(TAG, "Shader compile error ($type): $info")
        }
        return shader
    }

    fun createExternalOesTexture(): Int {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0])
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return tex[0]
    }

    fun createRgbaTexture(width: Int, height: Int): Int {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        return tex[0]
    }
}

object CinemaShaders {

    // 1. Cinema Screen Shader (supports both External OES Video and 2D Demo/Visualizer textures)
    const val SCREEN_VS = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        uniform mat4 uMvp;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val SCREEN_OES_FS = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision highp float;
        in vec2 vUv;
        uniform samplerExternalOES uTexOes;
        uniform mat4 uTexMatrix;
        out vec4 fragColor;
        void main() {
            vec2 uv = (uTexMatrix * vec4(vUv.x, 1.0 - vUv.y, 0.0, 1.0)).xy;
            vec3 col = texture(uTexOes, uv).rgb;
            fragColor = vec4(col, 1.0);
        }
    """

    const val SCREEN_2D_FS = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uTex2D;
        out vec4 fragColor;
        void main() {
            vec3 col = texture(uTex2D, vUv).rgb;
            fragColor = vec4(col, 1.0);
        }
    """

    // 2. Blur / Downsample Shader for Real-Time Screen Reflection & GI Pipeline
    const val QUAD_VS = """#version 300 es
        layout(location = 0) in vec2 aPos;
        layout(location = 1) in vec2 aUv;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """

    const val BLUR_OES_FS = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision mediump float;
        in vec2 vUv;
        uniform samplerExternalOES uTexOes;
        uniform mat4 uTexMatrix;
        uniform vec2 uDirection;
        uniform vec2 uResolution;
        out vec4 fragColor;
        void main() {
            vec2 texel = uDirection / uResolution;
            vec2 baseUv = (uTexMatrix * vec4(vUv.x, 1.0 - vUv.y, 0.0, 1.0)).xy;
            vec3 result = texture(uTexOes, baseUv).rgb * 0.227027;
            result += texture(uTexOes, clamp(baseUv + texel * 1.384615, 0.0, 1.0)).rgb * 0.316216;
            result += texture(uTexOes, clamp(baseUv - texel * 1.384615, 0.0, 1.0)).rgb * 0.316216;
            result += texture(uTexOes, clamp(baseUv + texel * 3.230769, 0.0, 1.0)).rgb * 0.070270;
            result += texture(uTexOes, clamp(baseUv - texel * 3.230769, 0.0, 1.0)).rgb * 0.070270;
            fragColor = vec4(result, 1.0);
        }
    """

    const val BLUR_2D_FS = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform sampler2D uTex2D;
        uniform vec2 uDirection;
        uniform vec2 uResolution;
        uniform float uFlipY;
        out vec4 fragColor;
        void main() {
            vec2 texel = uDirection / uResolution;
            vec2 uv = uFlipY > 0.5 ? vec2(vUv.x, 1.0 - vUv.y) : vUv;
            vec3 result = texture(uTex2D, uv).rgb * 0.227027;
            result += texture(uTex2D, clamp(uv + texel * 1.384615, 0.0, 1.0)).rgb * 0.316216;
            result += texture(uTex2D, clamp(uv - texel * 1.384615, 0.0, 1.0)).rgb * 0.316216;
            result += texture(uTex2D, clamp(uv + texel * 3.230769, 0.0, 1.0)).rgb * 0.070270;
            result += texture(uTex2D, clamp(uv - texel * 3.230769, 0.0, 1.0)).rgb * 0.070270;
            fragColor = vec4(result, 1.0);
        }
    """

    // 3. Lit Cinema Material Shader with Real-Time Screen Wall Reflections & GI Bounce
    const val LIT_VS = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        uniform mat4 uMvp;
        uniform mat4 uModel;
        out vec3 vWorldPos;
        out vec3 vWorldNormal;
        out vec2 vUv;
        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vWorldNormal = mat3(uModel) * aNormal;
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val LIT_FS = """#version 300 es
        precision highp float;
        in vec3 vWorldPos;
        in vec3 vWorldNormal;
        in vec2 vUv;

        uniform vec3 uBaseColor;
        uniform vec3 uEmissive;
        uniform float uRoughness;
        uniform float uBounceStrength;
        uniform float uSpecularStrength;
        uniform float uReflectionIntensity;
        uniform float uHouseLights;
        uniform vec3 uCameraPos;

        uniform vec3 uScreenCenter;
        uniform vec2 uScreenHalfSize;
        uniform sampler2D uReflectionMap;
        uniform sampler2D uGiMap;

        // Optional secondary dynamic light (e.g. Forest Campfire or Neon Horizon)
        uniform vec3 uAccentLightPos;
        uniform vec3 uAccentLightColor;
        uniform float uAccentLightIntensity;

        uniform vec3 uFogColor;
        uniform float uFogDensity;

        out vec4 fragColor;

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(uCameraPos - vWorldPos);

            // 1. Subtle house ambient + overhead soft key
            vec3 ambient = uBaseColor * (0.06 + uHouseLights * 0.42);
            vec3 houseDir = normalize(vec3(0.0, 1.0, 0.25));
            float houseDiff = max(dot(N, houseDir), 0.0);
            vec3 houseLit = uBaseColor * houseDiff * (0.04 + uHouseLights * 0.48);

            // 2. Real-time Screen GI Bounce (wide-angle diffuse bounce from movie screen)
            vec3 toScreen = uScreenCenter - vWorldPos;
            float distToScreen = length(toScreen);
            vec3 L = toScreen / max(distToScreen, 0.001);
            float facing = max(dot(N, L), 0.0);
            float screenForward = max(L.z, 0.0); // screen faces +Z
            // Approximate screen UV projection from world position
            vec2 giUv = clamp(
                vec2(
                    (vWorldPos.x - uScreenCenter.x) / (uScreenHalfSize.x * 2.6) + 0.5,
                    0.5 - (vWorldPos.y - uScreenCenter.y) / (uScreenHalfSize.y * 2.6)
                ),
                0.05, 0.95
            );
            vec3 giCol = texture(uGiMap, giUv).rgb;
            float atten = 1.0 / (1.0 + 0.014 * distToScreen * distToScreen);
            vec3 screenGi = giCol * uBaseColor * facing * (0.35 + 0.65 * screenForward) * atten * 6.5 * uBounceStrength * uReflectionIntensity;

            // 3. Real-time Screen Directional Specular Reflection (soft, physically-plausible falloff)
            vec3 R = reflect(-V, N);
            vec3 specRefl = vec3(0.0);
            if (R.z < -0.05) {
                float tHit = (uScreenCenter.z - vWorldPos.z) / R.z;
                if (tHit > 0.0) {
                    vec3 hitPos = vWorldPos + R * tHit;
                    vec2 specUv = vec2(
                        (hitPos.x - uScreenCenter.x) / (uScreenHalfSize.x * 2.0) + 0.5,
                        0.5 - (hitPos.y - uScreenCenter.y) / (uScreenHalfSize.y * 2.0)
                    );
                    if (specUv.x >= -0.25 && specUv.x <= 1.25 && specUv.y >= -0.25 && specUv.y <= 1.25) {
                        vec3 reflCol = texture(uReflectionMap, clamp(specUv, 0.01, 0.99)).rgb;
                        float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.0);
                        float smoothness = 1.0 - uRoughness;
                        float edgeX = smoothstep(-0.25, 0.08, specUv.x) * (1.0 - smoothstep(0.92, 1.25, specUv.x));
                        float edgeY = smoothstep(-0.25, 0.08, specUv.y) * (1.0 - smoothstep(0.92, 1.25, specUv.y));
                        float specAtten = 1.0 / (1.0 + 0.024 * tHit * tHit);
                        specRefl = reflCol * (0.14 + 0.86 * fresnel) * smoothness * edgeX * edgeY * specAtten * 1.45 * uSpecularStrength * uReflectionIntensity;
                    }
                }
            }

            // 4. Secondary accent point light (Campfire / Neon)
            vec3 accent = vec3(0.0);
            if (uAccentLightIntensity > 0.001) {
                vec3 aVec = uAccentLightPos - vWorldPos;
                float aDist = length(aVec);
                vec3 aDir = aVec / max(aDist, 0.001);
                float aDiff = max(dot(N, aDir), 0.0);
                float aAtten = 1.0 / (1.0 + 0.08 * aDist * aDist);
                accent = uBaseColor * uAccentLightColor * aDiff * aAtten * uAccentLightIntensity;
            }

            vec3 color = ambient + houseLit + screenGi + specRefl + accent + uEmissive;

            // Exponential fog (used in Forest & Neon environments)
            if (uFogDensity > 0.0001) {
                float viewDist = length(uCameraPos - vWorldPos);
                float fogFactor = 1.0 - exp(-uFogDensity * uFogDensity * viewDist * viewDist);
                color = mix(color, uFogColor, clamp(fogFactor, 0.0, 1.0));
            }

            // Soft Filmic tone mapping
            color = color / (color + vec3(0.85));
            color = pow(max(color, vec3(0.0)), vec3(1.0 / 1.1));
            fragColor = vec4(color, 1.0);
        }
    """

    // 4. Additive Projector Beam / Campfire Flame Shader
    const val ADDITIVE_VS = """#version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        uniform mat4 uMvp;
        out vec2 vUv;
        void main() {
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val ADDITIVE_FS = """#version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform vec3 uColor;
        uniform float uAlpha;
        out vec4 fragColor;
        void main() {
            float fade = clamp(1.0 - vUv.y, 0.0, 1.0);
            fragColor = vec4(uColor * fade * uAlpha, fade * uAlpha);
        }
    """

    // 5. VR Optical Barrel Distortion Shader (Side-by-Side Stereo Post-Process)
    const val VR_DISTORT_FS = """#version 300 es
        precision highp float;
        in vec2 vUv;
        uniform sampler2D uStereoTex;
        uniform float uDistortionK1;
        uniform float uDistortionK2;
        out vec4 fragColor;

        void main() {
            bool isRight = vUv.x >= 0.5;
            vec2 eyeUv = vec2(isRight ? (vUv.x - 0.5) * 2.0 : vUv.x * 2.0, vUv.y);
            vec2 p = eyeUv * 2.0 - 1.0;
            float r2 = dot(p, p);
            float scale = 1.0 + uDistortionK1 * r2 + uDistortionK2 * r2 * r2;
            vec2 distorted = p * scale;

            if (abs(distorted.x) > 1.0 || abs(distorted.y) > 1.0) {
                fragColor = vec4(0.0, 0.0, 0.0, 1.0);
                return;
            }

            vec2 sampleEyeUv = distorted * 0.5 + 0.5;
            float xMin = isRight ? 0.5 : 0.0;
            float u = xMin + sampleEyeUv.x * 0.5;
            fragColor = texture(uStereoTex, vec2(u, sampleEyeUv.y));
        }
    """
}
