package com.lumiere.vrcinema.cinema

import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class RenderBatch(
    val mesh: GpuMesh,
    val baseR: Float,
    val baseG: Float,
    val baseB: Float,
    val emissiveR: Float = 0f,
    val emissiveG: Float = 0f,
    val emissiveB: Float = 0f,
    val roughness: Float = 0.75f,
    val bounceStrength: Float = 1.0f,
    val specularStrength: Float = 0.5f,
    val modelMatrix: FloatArray = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
)

data class AdditiveBatch(
    val mesh: GpuMesh,
    val r: Float,
    val g: Float,
    val b: Float,
    val alpha: Float,
    val modelMatrix: FloatArray = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
)

class CinemaSceneData(
    val env: CinemaEnvironment,
    val batches: List<RenderBatch>,
    val additiveBatches: List<AdditiveBatch>,
    var screenMesh: GpuMesh,
    val screenModelMatrix: FloatArray,
    val fogDensity: Float = 0f,
    val accentLightPos: FloatArray = floatArrayOf(0f, 0f, 0f),
    val accentLightColor: FloatArray = floatArrayOf(0f, 0f, 0f),
    var accentLightIntensity: Float = 0f
) {
    fun updateScreenCurve(curve: Float) {
        screenMesh.dispose()
        val factor = when (env) {
            CinemaEnvironment.IMAX -> curve
            CinemaEnvironment.FOREST -> curve * 0.35f
            CinemaEnvironment.LOUNGE -> curve * 0.45f
            CinemaEnvironment.NEON -> curve * 0.65f
        }
        screenMesh = MeshFactory.createCurvedScreen(
            env.screenHalfW * 2f,
            env.screenHalfH * 2f,
            factor
        )
    }

    fun dispose() {
        batches.forEach { it.mesh.dispose() }
        additiveBatches.forEach { it.mesh.dispose() }
        screenMesh.dispose()
    }
}

object CinemaSceneFactory {

    fun buildAll(): Map<CinemaEnvironment, CinemaSceneData> = mapOf(
        CinemaEnvironment.IMAX to buildImaxScene(),
        CinemaEnvironment.FOREST to buildForestScene(),
        CinemaEnvironment.LOUNGE to buildLoungeScene(),
        CinemaEnvironment.NEON to buildNeonScene()
    )

    private fun buildImaxScene(): CinemaSceneData {
        val env = CinemaEnvironment.IMAX
        val batches = ArrayList<RenderBatch>()
        val screenW = env.screenHalfW * 2f
        val screenH = env.screenHalfH * 2f
        val screenY = env.screenCenterY
        val screenZ = env.screenCenterZ

        // 1. Velvet masking frame
        val frameBuilder = MeshDataBuilder()
        frameBuilder.addBox(0f, screenY + screenH / 2f + 0.32f, screenZ + 0.2f, screenW + 1.2f, 0.65f, 0.24f)
        frameBuilder.addBox(0f, screenY - screenH / 2f - 0.32f, screenZ + 0.2f, screenW + 1.2f, 0.65f, 0.24f)
        frameBuilder.addBox(-screenW / 2f - 0.32f, screenY, screenZ + 0.2f, 0.65f, screenH + 0.8f, 0.24f)
        frameBuilder.addBox(screenW / 2f + 0.32f, screenY, screenZ + 0.2f, 0.65f, screenH + 0.8f, 0.24f)
        batches.add(RenderBatch(frameBuilder.build(), 0.02f, 0.02f, 0.03f, roughness = 0.95f, bounceStrength = 0.2f, specularStrength = 0.1f))

        // 2. Proscenium stage apron & side aisles (matte-satin dark slate so under-screen reflection is subtle & natural)
        val aisleBuilder = MeshDataBuilder()
        aisleBuilder.addBox(0f, 0.25f, screenZ + 2.1f, 22f, 0.5f, 4.2f)
        aisleBuilder.addBox(-7.4f, 0.02f, 1.5f, 2.0f, 0.08f, 24f)
        aisleBuilder.addBox(7.4f, 0.02f, 1.5f, 2.0f, 0.08f, 24f)
        batches.add(RenderBatch(aisleBuilder.build(), 0.055f, 0.06f, 0.075f, roughness = 0.52f, bounceStrength = 0.55f, specularStrength = 0.45f))

        // 3. Walls & Ceiling
        val wallBuilder = MeshDataBuilder()
        wallBuilder.addBox(-11.4f, 6.2f, -1.0f, 0.4f, 13.5f, 28f)
        wallBuilder.addBox(11.4f, 6.2f, -1.0f, 0.4f, 13.5f, 28f)
        wallBuilder.addBox(0f, 6.2f, 12.8f, 23f, 13.5f, 0.4f)
        wallBuilder.addBox(0f, 6.2f, -13.6f, 23f, 13.5f, 0.4f)
        batches.add(RenderBatch(wallBuilder.build(), 0.085f, 0.095f, 0.125f, roughness = 0.80f, bounceStrength = 1.35f, specularStrength = 0.4f))

        val ceilingBuilder = MeshDataBuilder()
        ceilingBuilder.addBox(0f, 12.5f, -1.0f, 23f, 0.4f, 28f)
        for (i in 0..5) {
            ceilingBuilder.addBox(0f, 11.9f, -9.5f + i * 3.8f, 22f, 0.45f, 0.35f)
        }
        batches.add(RenderBatch(ceilingBuilder.build(), 0.065f, 0.075f, 0.10f, roughness = 0.72f, bounceStrength = 1.4f, specularStrength = 0.55f))

        // 4. Acoustic wood slats on left & right walls
        val slatBuilder = MeshDataBuilder()
        for (i in 0..13) {
            val z = -10.5f + i * 1.65f
            slatBuilder.addBox(-11.05f, 6.0f, z, 0.28f, 11.2f, 0.42f)
            slatBuilder.addBox(11.05f, 6.0f, z, 0.28f, 11.2f, 0.42f)
        }
        batches.add(RenderBatch(slatBuilder.build(), 0.165f, 0.12f, 0.098f, roughness = 0.28f, bounceStrength = 1.05f, specularStrength = 1.35f))

        // 5. Tiered floor risers + Velvet Auditorium Seats (6 rows x 11 cols)
        val riserBuilder = MeshDataBuilder()
        val seatVelvetBuilder = MeshDataBuilder()
        val seatTrimBuilder = MeshDataBuilder()
        val ledBuilder = MeshDataBuilder()

        for (r in 0 until AuditoriumSeats.ROWS) {
            val z = -5.4f + r * 2.55f
            val yBase = r * 0.56f
            riserBuilder.addBox(0f, yBase * 0.5f, z, 13.4f, yBase + 0.15f, 2.5f)
            // Subtle warm amber aisle step LEDs
            ledBuilder.addBox(-6.6f, yBase + 0.1f, z - 0.9f, 0.22f, 0.05f, 0.45f)
            ledBuilder.addBox(6.6f, yBase + 0.1f, z - 0.9f, 0.22f, 0.05f, 0.45f)

            for (c in 0 until AuditoriumSeats.COLS) {
                if (c == 2 || c == 8) continue // side walkways
                val x = (c - 5) * 1.15f
                // Seat cushion & backrest
                seatVelvetBuilder.addBox(x, yBase + 0.46f, z, 0.72f, 0.18f, 0.65f)
                seatVelvetBuilder.addBox(x, yBase + 0.88f, z + 0.28f, 0.70f, 0.82f, 0.16f)
                // Armrests
                seatTrimBuilder.addBox(x - 0.40f, yBase + 0.62f, z + 0.02f, 0.09f, 0.12f, 0.56f)
                seatTrimBuilder.addBox(x + 0.40f, yBase + 0.62f, z + 0.02f, 0.09f, 0.12f, 0.56f)
            }
        }
        batches.add(RenderBatch(riserBuilder.build(), 0.095f, 0.075f, 0.105f, roughness = 0.88f, bounceStrength = 0.9f, specularStrength = 0.2f))
        batches.add(RenderBatch(seatVelvetBuilder.build(), 0.25f, 0.075f, 0.12f, roughness = 0.75f, bounceStrength = 1.05f, specularStrength = 0.4f))
        batches.add(RenderBatch(seatTrimBuilder.build(), 0.14f, 0.15f, 0.19f, roughness = 0.26f, bounceStrength = 0.5f, specularStrength = 1.3f))
        batches.add(RenderBatch(ledBuilder.build(), 0.95f, 0.62f, 0.18f, emissiveR = 0.55f, emissiveG = 0.32f, emissiveB = 0.08f, roughness = 0.3f, bounceStrength = 0.2f, specularStrength = 0.2f))

        // 6. Projector beam cone (additive)
        val beamBuilder = MeshDataBuilder()
        beamBuilder.addCylinder(0f, 7.6f, 0.0f, 0.22f, 7.2f, 24.4f, 16)
        val beamMatrix = FloatArray(16)
        Matrix.setIdentityM(beamMatrix, 0)
        Matrix.translateM(beamMatrix, 0, 0f, 7.2f, -0.2f)
        Matrix.rotateM(beamMatrix, 0, 96f, 1f, 0f, 0f)
        val additive = listOf(
            AdditiveBatch(beamBuilder.build(), 0.65f, 0.78f, 1.0f, 0.06f, beamMatrix)
        )

        val screenMatrix = FloatArray(16).apply {
            Matrix.setIdentityM(this, 0)
            Matrix.translateM(this, 0, env.screenCenterX, env.screenCenterY, env.screenCenterZ)
        }

        return CinemaSceneData(
            env = env,
            batches = batches,
            additiveBatches = additive,
            screenMesh = MeshFactory.createCurvedScreen(screenW, screenH, 0.35f),
            screenModelMatrix = screenMatrix
        )
    }

    private fun buildForestScene(): CinemaSceneData {
        val env = CinemaEnvironment.FOREST
        val batches = ArrayList<RenderBatch>()
        val screenW = env.screenHalfW * 2f
        val screenH = env.screenHalfH * 2f

        // Ground clearing
        val groundBuilder = MeshDataBuilder()
        groundBuilder.addPlaneXZ(0f, 0f, 0f, 72f, 72f)
        batches.add(RenderBatch(groundBuilder.build(), 0.075f, 0.10f, 0.08f, roughness = 0.92f, bounceStrength = 1.1f, specularStrength = 0.2f))

        // Screen frame & wooden support poles
        val frameBuilder = MeshDataBuilder()
        frameBuilder.addBox(0f, env.screenCenterY + screenH / 2f + 0.14f, env.screenCenterZ, screenW + 0.5f, 0.26f, 0.16f)
        frameBuilder.addBox(0f, env.screenCenterY - screenH / 2f - 0.14f, env.screenCenterZ, screenW + 0.5f, 0.26f, 0.16f)
        batches.add(RenderBatch(frameBuilder.build(), 0.04f, 0.045f, 0.055f, roughness = 0.85f, bounceStrength = 0.3f, specularStrength = 0.2f))

        // Trunks, poles, logs, benches
        val barkBuilder = MeshDataBuilder()
        barkBuilder.addCylinder(-screenW / 2f - 0.35f, 5f, env.screenCenterZ, 0.09f, 0.12f, 10f, 10)
        barkBuilder.addCylinder(screenW / 2f + 0.35f, 5f, env.screenCenterZ, 0.09f, 0.12f, 10f, 10)

        // Log benches around campfire
        barkBuilder.addBox(-2.8f, 0.28f, -1.8f, 0.52f, 0.52f, 2.4f)
        barkBuilder.addBox(2.8f, 0.28f, -1.8f, 0.52f, 0.52f, 2.4f)
        barkBuilder.addBox(0f, 0.28f, 1.5f, 2.6f, 0.52f, 0.52f)

        val foliageBuilder = MeshDataBuilder()
        val treeCount = 38
        for (i in 0 until treeCount) {
            val angle = (i.toFloat() / treeCount) * (2f * PI.toFloat())
            val ring = if (i % 2 == 0) 12.8f else 18.8f
            var x = sin(angle) * ring + sin(i * 7.3f) * 1.5f
            var z = cos(angle) * ring - 2.0f + cos(i * 4.1f) * 1.5f
            if (z < -3.5f && z > -11.5f && kotlin.math.abs(x) < 7.2f) {
                z -= 6.8f
            }
            val s = 0.85f + ((i * 17) % 10) * 0.045f
            barkBuilder.addCylinder(x, 4.8f * s, z, 0.16f * s, 0.30f * s, 9.6f * s, 7)
            foliageBuilder.addCone(x, 5.2f * s, z, 2.1f * s, 4.6f * s, 7)
            foliageBuilder.addCone(x, 7.4f * s, z, 1.6f * s, 4.0f * s, 7)
            foliageBuilder.addCone(x, 9.4f * s, z, 1.1f * s, 3.4f * s, 7)
        }
        batches.add(RenderBatch(barkBuilder.build(), 0.14f, 0.105f, 0.086f, roughness = 0.90f, bounceStrength = 1.15f, specularStrength = 0.25f))
        batches.add(RenderBatch(foliageBuilder.build(), 0.065f, 0.145f, 0.10f, roughness = 0.85f, bounceStrength = 1.3f, specularStrength = 0.35f))

        // Campfire rocks
        val rockBuilder = MeshDataBuilder()
        val fireZ = -3.4f
        for (i in 0 until 10) {
            val a = (i.toFloat() / 10f) * (2f * PI.toFloat())
            rockBuilder.addBox(cos(a) * 0.82f, 0.14f, fireZ + sin(a) * 0.82f, 0.36f, 0.24f, 0.34f)
        }
        batches.add(RenderBatch(rockBuilder.build(), 0.18f, 0.18f, 0.20f, roughness = 0.85f, bounceStrength = 1.0f, specularStrength = 0.45f))

        // Campfire flame cones (additive)
        val flameOuterBuilder = MeshDataBuilder()
        flameOuterBuilder.addCone(0f, 0.55f, fireZ, 0.36f, 0.95f, 10)
        val flameInnerBuilder = MeshDataBuilder()
        flameInnerBuilder.addCone(0f, 0.44f, fireZ, 0.20f, 0.65f, 8)
        val additive = listOf(
            AdditiveBatch(flameOuterBuilder.build(), 1.0f, 0.48f, 0.16f, 0.85f),
            AdditiveBatch(flameInnerBuilder.build(), 1.0f, 0.82f, 0.40f, 0.92f)
        )

        val screenMatrix = FloatArray(16).apply {
            Matrix.setIdentityM(this, 0)
            Matrix.translateM(this, 0, env.screenCenterX, env.screenCenterY, env.screenCenterZ)
        }

        return CinemaSceneData(
            env = env,
            batches = batches,
            additiveBatches = additive,
            screenMesh = MeshFactory.createCurvedScreen(screenW, screenH, 0.12f),
            screenModelMatrix = screenMatrix,
            fogDensity = 0.022f,
            accentLightPos = floatArrayOf(0f, 0.95f, fireZ),
            accentLightColor = floatArrayOf(1.0f, 0.48f, 0.16f),
            accentLightIntensity = 3.8f
        )
    }

    private fun buildLoungeScene(): CinemaSceneData {
        val env = CinemaEnvironment.LOUNGE
        val batches = ArrayList<RenderBatch>()
        val screenW = env.screenHalfW * 2f
        val screenH = env.screenHalfH * 2f

        // Glossy dark marble floor (high specular screen reflection!)
        val marbleBuilder = MeshDataBuilder()
        marbleBuilder.addPlaneXZ(0f, 0f, 0f, 22f, 22f)
        batches.add(RenderBatch(marbleBuilder.build(), 0.09f, 0.095f, 0.115f, roughness = 0.14f, bounceStrength = 0.8f, specularStrength = 1.85f))

        // Penthouse walls & ceiling
        val wallBuilder = MeshDataBuilder()
        wallBuilder.addBox(0f, 3.6f, -8.5f, 20f, 7.2f, 0.4f)
        wallBuilder.addBox(-9.6f, 3.6f, 0f, 0.4f, 7.2f, 18f)
        wallBuilder.addBox(0f, 3.6f, 8.8f, 20f, 7.2f, 0.4f)
        wallBuilder.addBox(0f, 7.0f, 0f, 20f, 0.4f, 18f)
        batches.add(RenderBatch(wallBuilder.build(), 0.12f, 0.11f, 0.13f, roughness = 0.65f, bounceStrength = 1.25f, specularStrength = 0.6f))

        // Wood lounge paneling & coffee table
        val woodBuilder = MeshDataBuilder()
        for (i in -4..4) {
            woodBuilder.addBox(i * 1.4f, 3.5f, -8.25f, 0.22f, 6.6f, 0.18f)
        }
        woodBuilder.addBox(0f, 0.42f, -3.4f, 2.6f, 0.12f, 1.2f)
        woodBuilder.addBox(-1.0f, 0.2f, -3.4f, 0.12f, 0.4f, 0.9f)
        woodBuilder.addBox(1.0f, 0.2f, -3.4f, 0.12f, 0.4f, 0.9f)
        batches.add(RenderBatch(woodBuilder.build(), 0.20f, 0.14f, 0.10f, roughness = 0.35f, bounceStrength = 1.0f, specularStrength = 1.15f))

        // Plush cream/slate VIP sofas
        val sofaBuilder = MeshDataBuilder()
        sofaBuilder.addBox(0f, 0.45f, -0.5f, 5.2f, 0.45f, 1.4f)
        sofaBuilder.addBox(0f, 0.92f, 0.1f, 5.2f, 0.75f, 0.32f)
        sofaBuilder.addBox(-2.55f, 0.68f, -0.5f, 0.32f, 0.55f, 1.4f)
        sofaBuilder.addBox(2.55f, 0.68f, -0.5f, 0.32f, 0.55f, 1.4f)
        // Second row lounge daybeds
        sofaBuilder.addBox(-2.2f, 0.45f, 2.6f, 2.0f, 0.45f, 1.5f)
        sofaBuilder.addBox(2.2f, 0.45f, 2.6f, 2.0f, 0.45f, 1.5f)
        batches.add(RenderBatch(sofaBuilder.build(), 0.24f, 0.23f, 0.26f, roughness = 0.78f, bounceStrength = 1.15f, specularStrength = 0.4f))

        // Right-side panoramic skyline towers outside glass
        val cityBuilder = MeshDataBuilder()
        for (i in 0..9) {
            val z = -7f + i * 1.6f
            val h = 3.5f + ((i * 29) % 7) * 0.9f
            cityBuilder.addBox(13.5f + (i % 3) * 1.8f, h * 0.5f, z, 1.4f, h, 1.4f)
        }
        batches.add(RenderBatch(cityBuilder.build(), 0.06f, 0.08f, 0.14f, emissiveR = 0.08f, emissiveG = 0.12f, emissiveB = 0.22f, roughness = 0.4f, bounceStrength = 0.4f, specularStrength = 0.8f))

        val screenMatrix = FloatArray(16).apply {
            Matrix.setIdentityM(this, 0)
            Matrix.translateM(this, 0, env.screenCenterX, env.screenCenterY, env.screenCenterZ)
        }

        return CinemaSceneData(
            env = env,
            batches = batches,
            additiveBatches = emptyList(),
            screenMesh = MeshFactory.createCurvedScreen(screenW, screenH, 0.15f),
            screenModelMatrix = screenMatrix,
            accentLightPos = floatArrayOf(0f, 6.2f, 0f),
            accentLightColor = floatArrayOf(1.0f, 0.84f, 0.62f),
            accentLightIntensity = 1.2f
        )
    }

    private fun buildNeonScene(): CinemaSceneData {
        val env = CinemaEnvironment.NEON
        val batches = ArrayList<RenderBatch>()
        val screenW = env.screenHalfW * 2f
        val screenH = env.screenHalfH * 2f

        // Mirror-dark cyber floor
        val floorBuilder = MeshDataBuilder()
        floorBuilder.addPlaneXZ(0f, 0f, 0f, 64f, 64f)
        batches.add(RenderBatch(floorBuilder.build(), 0.04f, 0.03f, 0.08f, roughness = 0.12f, bounceStrength = 0.85f, specularStrength = 1.9f))

        // Glowing synthwave grid lines
        val gridCyanBuilder = MeshDataBuilder()
        val gridMagentaBuilder = MeshDataBuilder()
        for (i in -10..10) {
            gridCyanBuilder.addBox(i * 2.2f, 0.02f, -2f, 0.05f, 0.02f, 44f)
            gridMagentaBuilder.addBox(0f, 0.02f, -18f + i * 2.2f, 44f, 0.02f, 0.05f)
        }
        batches.add(RenderBatch(gridCyanBuilder.build(), 0.15f, 0.85f, 1.0f, emissiveR = 0.08f, emissiveG = 0.52f, emissiveB = 0.72f, roughness = 0.2f, bounceStrength = 0.4f, specularStrength = 0.6f))
        batches.add(RenderBatch(gridMagentaBuilder.build(), 0.95f, 0.20f, 0.75f, emissiveR = 0.55f, emissiveG = 0.10f, emissiveB = 0.45f, roughness = 0.2f, bounceStrength = 0.4f, specularStrength = 0.6f))

        // Floating neon monolith pillars
        val pillarBuilder = MeshDataBuilder()
        for (i in 0..5) {
            val z = -9.5f + i * 3.6f
            val h = 6.5f + (i % 2) * 2.2f
            pillarBuilder.addBox(-10.5f, h * 0.5f, z, 0.65f, h, 0.65f)
            pillarBuilder.addBox(10.5f, h * 0.5f, z, 0.65f, h, 0.65f)
        }
        batches.add(RenderBatch(pillarBuilder.build(), 0.09f, 0.06f, 0.16f, roughness = 0.25f, bounceStrength = 1.3f, specularStrength = 1.5f))

        // Screen border glow frame
        val frameBuilder = MeshDataBuilder()
        frameBuilder.addBox(0f, env.screenCenterY + screenH / 2f + 0.18f, env.screenCenterZ, screenW + 0.6f, 0.18f, 0.18f)
        frameBuilder.addBox(0f, env.screenCenterY - screenH / 2f - 0.18f, env.screenCenterZ, screenW + 0.6f, 0.18f, 0.18f)
        batches.add(RenderBatch(frameBuilder.build(), 0.2f, 0.9f, 1.0f, emissiveR = 0.12f, emissiveG = 0.55f, emissiveB = 0.85f, roughness = 0.2f, bounceStrength = 0.5f, specularStrength = 0.9f))

        val screenMatrix = FloatArray(16).apply {
            Matrix.setIdentityM(this, 0)
            Matrix.translateM(this, 0, env.screenCenterX, env.screenCenterY, env.screenCenterZ)
        }

        return CinemaSceneData(
            env = env,
            batches = batches,
            additiveBatches = emptyList(),
            screenMesh = MeshFactory.createCurvedScreen(screenW, screenH, 0.28f),
            screenModelMatrix = screenMatrix,
            fogDensity = 0.018f,
            accentLightPos = floatArrayOf(0f, 3.0f, 4.0f),
            accentLightColor = floatArrayOf(0.85f, 0.22f, 0.95f),
            accentLightIntensity = 1.8f
        )
    }
}
