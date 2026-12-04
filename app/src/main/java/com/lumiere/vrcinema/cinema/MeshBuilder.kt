package com.lumiere.vrcinema.cinema

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GpuMesh(
    val vao: Int,
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int
) {
    fun draw() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun dispose() {
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo, ibo), 0)
    }
}

class MeshDataBuilder {
    private val vertices = ArrayList<Float>(1024)
    private val indices = ArrayList<Int>(1024)

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int {
        val idx = vertices.size / 8
        vertices.add(x); vertices.add(y); vertices.add(z)
        vertices.add(nx); vertices.add(ny); vertices.add(nz)
        vertices.add(u); vertices.add(v)
        return idx
    }

    fun addTriangle(a: Int, b: Int, c: Int) {
        indices.add(a); indices.add(b); indices.add(c)
    }

    fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f

        fun quad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            nx: Float, ny: Float, nz: Float
        ) {
            val i0 = addVertex(cx + x0, cy + y0, cz + z0, nx, ny, nz, 0f, 0f)
            val i1 = addVertex(cx + x1, cy + y1, cz + z1, nx, ny, nz, 1f, 0f)
            val i2 = addVertex(cx + x2, cy + y2, cz + z2, nx, ny, nz, 1f, 1f)
            val i3 = addVertex(cx + x3, cy + y3, cz + z3, nx, ny, nz, 0f, 1f)
            addTriangle(i0, i1, i2)
            addTriangle(i0, i2, i3)
        }

        // Front (+Z)
        quad(-hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0f, 0f, 1f)
        // Back (-Z)
        quad(hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0f, 0f, -1f)
        // Left (-X)
        quad(-hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1f, 0f, 0f)
        // Right (+X)
        quad(hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1f, 0f, 0f)
        // Top (+Y)
        quad(-hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz, 0f, 1f, 0f)
        // Bottom (-Y)
        quad(-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, 0f, -1f, 0f)
    }

    fun addCylinder(
        cx: Float, cy: Float, cz: Float,
        radiusTop: Float, radiusBottom: Float, height: Float,
        segments: Int = 12
    ) {
        val hy = height * 0.5f
        val startIdx = vertices.size / 8
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val theta = u * (2.0 * PI).toFloat()
            val ct = cos(theta)
            val st = sin(theta)

            val nx = ct
            val nz = st
            addVertex(cx + ct * radiusTop, cy + hy, cz + st * radiusTop, nx, 0.1f, nz, u, 0f)
            addVertex(cx + ct * radiusBottom, cy - hy, cz + st * radiusBottom, nx, 0.1f, nz, u, 1f)
        }
        for (i in 0 until segments) {
            val a = startIdx + i * 2
            val b = a + 1
            val c = a + 2
            val d = a + 3
            addTriangle(a, b, d)
            addTriangle(a, d, c)
        }
    }

    fun addCone(cx: Float, cy: Float, cz: Float, radius: Float, height: Float, segments: Int = 10) {
        addCylinder(cx, cy, cz, 0.001f, radius, height, segments)
    }

    fun addPlaneXZ(cx: Float, cy: Float, cz: Float, width: Float, depth: Float) {
        val hx = width * 0.5f
        val hz = depth * 0.5f
        val i0 = addVertex(cx - hx, cy, cz + hz, 0f, 1f, 0f, 0f, 1f)
        val i1 = addVertex(cx + hx, cy, cz + hz, 0f, 1f, 0f, 1f, 1f)
        val i2 = addVertex(cx + hx, cy, cz - hz, 0f, 1f, 0f, 1f, 0f)
        val i3 = addVertex(cx - hx, cy, cz - hz, 0f, 1f, 0f, 0f, 0f)
        addTriangle(i0, i1, i2)
        addTriangle(i0, i2, i3)
    }

    fun build(): GpuMesh {
        val vArr = vertices.toFloatArray()
        val iArr = indices.toIntArray()

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(vArr.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().put(vArr)
        vBuf.position(0)

        val iBuf: IntBuffer = ByteBuffer.allocateDirect(iArr.size * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer().put(iArr)
        iBuf.position(0)

        val vao = IntArray(1)
        val vbo = IntArray(1)
        val ibo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glGenBuffers(1, ibo, 0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vArr.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, iArr.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindVertexArray(0)
        return GpuMesh(vao[0], vbo[0], ibo[0], iArr.size)
    }
}

object MeshFactory {
    fun createCurvedScreen(width: Float, height: Float, curveAmount: Float, segX: Int = 44, segY: Int = 16): GpuMesh {
        val builder = MeshDataBuilder()
        val maxDepth = 1.65f * curveAmount
        val halfW = width * 0.5f

        for (iy in 0..segY) {
            val v = iy.toFloat() / segY
            val y = (0.5f - v) * height
            for (ix in 0..segX) {
                val u = ix.toFloat() / segX
                val x = (u - 0.5f) * width
                val nx = x / halfW
                val z = maxDepth * (nx * nx)
                // Analytical normal for parabola z = maxDepth * (x/halfW)^2
                val dzdx = (2f * maxDepth * x) / (halfW * halfW)
                val len = sqrt(dzdx * dzdx + 1f)
                builder.addVertex(x, y, z, -dzdx / len, 0f, 1f / len, u, v)
            }
        }
        val stride = segX + 1
        for (iy in 0 until segY) {
            for (ix in 0 until segX) {
                val a = iy * stride + ix
                val b = a + 1
                val c = a + stride
                val d = c + 1
                builder.addTriangle(a, c, d)
                builder.addTriangle(a, d, b)
            }
        }
        return builder.build()
    }

    fun createFullscreenQuad(): GpuMesh {
        val verts = floatArrayOf(
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
             1f,  1f, 1f, 1f,
            -1f,  1f, 0f, 1f
        )
        val idx = intArrayOf(0, 1, 2, 0, 2, 3)

        val vBuf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(verts)
        vBuf.position(0)
        val iBuf = ByteBuffer.allocateDirect(idx.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().put(idx)
        iBuf.position(0)

        val vao = IntArray(1)
        val vbo = IntArray(1)
        val ibo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glGenBuffers(1, ibo, 0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)
        return GpuMesh(vao[0], vbo[0], ibo[0], 6)
    }
}
