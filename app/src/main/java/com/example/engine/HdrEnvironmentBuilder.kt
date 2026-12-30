package com.example.engine

import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.utils.IBLPrefilterContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates true HDR equirectangular panoramas in memory and runs Filament's GPU
 * IBLPrefilterContext (EquirectangularToCubemap + SpecularFilter) to produce crisp
 * mipmapped specular reflection cubemaps and atmospheric skyboxes.
 */
object HdrEnvironmentBuilder {
    private const val TAG = "HdrEnvironmentBuilder"

    data class EnvironmentBundle(
        val skybox: Skybox,
        val indirectLight: IndirectLight,
        val skyboxCubemap: Texture?,
        val reflectionCubemap: Texture?,
    ) {
        fun destroy(engine: Engine) {
            runCatching { engine.destroySkybox(skybox) }
            runCatching { engine.destroyIndirectLight(indirectLight) }
            skyboxCubemap?.let { tex -> runCatching { engine.destroyTexture(tex) } }
            reflectionCubemap?.let { refl ->
                if (refl !== skyboxCubemap) {
                    runCatching { engine.destroyTexture(refl) }
                }
            }
        }
    }

    /**
     * Golden-hour alpine anime sky HDR environment for Sakura Sky Citadel.
     * Features deep cobalt zenith, luminous sunset clouds, glowing solar disc,
     * and rich warm/cool valley bounce for realistic water, stone, and metal reflections.
     */
    fun createArenaEnvironment(engine: Engine): EnvironmentBundle {
        val sh = floatArrayOf(
            1.02f, 0.94f, 0.90f,
            0.28f, 0.34f, 0.56f,
            0.22f, 0.16f, 0.10f,
            0.34f, 0.24f, 0.14f,
        )
        return buildFromEquirect(
            engine = engine,
            width = 256,
            height = 128,
            irradianceSh = sh,
            iblIntensity = 34_000f,
            skyboxIntensity = 28_000f,
            showSun = true,
            sampleFn = ::sampleGoldenHourArenaHdr,
        )
    }

    /**
     * High-contrast obsidian & cyber-rim studio HDR environment for Character Select & 3D Studio.
     * Injects bright studio softboxes into the reflection cubemap so brushed armor, gold trim,
     * leather, skin, and anime hair strands gleam realistically.
     */
    fun createStudioEnvironment(engine: Engine): EnvironmentBundle {
        val sh = floatArrayOf(
            0.68f, 0.72f, 0.82f,
            0.16f, 0.22f, 0.34f,
            0.08f, 0.06f, 0.08f,
            0.18f, 0.10f, 0.10f,
        )
        return buildFromEquirect(
            engine = engine,
            width = 192,
            height = 96,
            irradianceSh = sh,
            iblIntensity = 36_000f,
            skyboxIntensity = 18_000f,
            showSun = false,
            sampleFn = ::sampleStudioSoftboxHdr,
        )
    }

    internal fun maxMipLevels(width: Int, height: Int): Int {
        val maxDim = max(width, height).coerceAtLeast(1)
        return (31 - Integer.numberOfLeadingZeros(maxDim)) + 1
    }

    private fun buildFromEquirect(
        engine: Engine,
        width: Int,
        height: Int,
        irradianceSh: FloatArray,
        iblIntensity: Float,
        skyboxIntensity: Float,
        showSun: Boolean,
        sampleFn: (dx: Float, dy: Float, dz: Float, outRgb: FloatArray) -> Unit,
    ): EnvironmentBundle {
        val maxTexSize = runCatching {
            Texture.getMaxTextureSize(engine, Texture.Sampler.SAMPLER_2D)
        }.getOrDefault(0)
        val mipLevels = maxMipLevels(width, height)

        val chosenFormat = sequenceOf(
            Texture.InternalFormat.RGBA16F,
            Texture.InternalFormat.RGBA8,
            Texture.InternalFormat.SRGB8_A8,
        ).firstOrNull { fmt ->
            runCatching {
                Texture.isTextureFormatSupported(engine, fmt) &&
                    Texture.isTextureFormatMipmappable(engine, fmt)
            }.getOrDefault(false)
        }

        if (chosenFormat == null || maxTexSize < max(width, height)) {
            Log.w(
                TAG,
                "No mipmappable HDR/LDR equirect format supported (maxTexSize=$maxTexSize); using SH IBL fallback",
            )
            return createFallbackBundle(engine, irradianceSh, iblIntensity)
        }

        val useHdr16 = chosenFormat == Texture.InternalFormat.RGBA16F
        var equirect: Texture? = null
        var skyCubemap: Texture? = null
        var reflCubemap: Texture? = null
        var prefilterCtx: IBLPrefilterContext? = null
        var equirectToCube: IBLPrefilterContext.EquirectangularToCubemap? = null
        var specFilter: IBLPrefilterContext.SpecularFilter? = null

        val result = runCatching {
            val rgb = FloatArray(3)
            val buffer = if (useHdr16) {
                val buf = ByteBuffer.allocateDirect(width * height * 8).order(ByteOrder.nativeOrder())
                for (y in 0 until height) {
                    val v = (y + 0.5f) / height
                    val theta = v * PI.toFloat() // 0 = zenith (+Y), PI = nadir (-Y)
                    val sinT = sin(theta)
                    val cosT = cos(theta)
                    for (x in 0 until width) {
                        val u = (x + 0.5f) / width
                        val phi = (u - 0.5f) * (2f * PI.toFloat())
                        val dx = sinT * cos(phi)
                        val dy = cosT
                        val dz = sinT * sin(phi)
                        sampleFn(dx, dy, dz, rgb)
                        buf.putShort(floatToHalfBits(rgb[0]))
                        buf.putShort(floatToHalfBits(rgb[1]))
                        buf.putShort(floatToHalfBits(rgb[2]))
                        buf.putShort(floatToHalfBits(1.0f))
                    }
                }
                buf.rewind()
                buf
            } else {
                val buf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
                for (y in 0 until height) {
                    val v = (y + 0.5f) / height
                    val theta = v * PI.toFloat()
                    val sinT = sin(theta)
                    val cosT = cos(theta)
                    for (x in 0 until width) {
                        val u = (x + 0.5f) / width
                        val phi = (u - 0.5f) * (2f * PI.toFloat())
                        val dx = sinT * cos(phi)
                        val dy = cosT
                        val dz = sinT * sin(phi)
                        sampleFn(dx, dy, dz, rgb)
                        // Reinhard tone compression into RGBA8/SRGB8_A8 fallback
                        val r = ((rgb[0] / (1f + rgb[0])).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        val g = ((rgb[1] / (1f + rgb[1])).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        val b = ((rgb[2] / (1f + rgb[2])).coerceIn(0f, 1f) * 255f).toInt().toByte()
                        buf.put(r); buf.put(g); buf.put(b); buf.put(255.toByte())
                    }
                }
                buf.rewind()
                buf
            }

            // Filament's EquirectangularToCubemap requires ALL mipmap levels allocated + GEN_MIPMAPPABLE usage.
            val tex = Texture.Builder()
                .width(width)
                .height(height)
                .levels(mipLevels)
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(chosenFormat)
                .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
                .build(engine)
            equirect = tex

            val descriptor = Texture.PixelBufferDescriptor(
                buffer,
                Texture.Format.RGBA,
                if (useHdr16) Texture.Type.HALF else Texture.Type.UBYTE,
            )
            tex.setImage(engine, 0, descriptor)
            tex.generateMipmaps(engine)

            check(tex.levels == mipLevels && tex.target == Texture.Sampler.SAMPLER_2D) {
                "Invalid equirect texture levels=${tex.levels} (expected $mipLevels), target=${tex.target}"
            }

            val ctx = IBLPrefilterContext(engine)
            prefilterCtx = ctx
            val e2c = IBLPrefilterContext.EquirectangularToCubemap(ctx)
            equirectToCube = e2c
            val sf = IBLPrefilterContext.SpecularFilter(ctx)
            specFilter = sf

            val skyCube = e2c.run(tex)
            skyCubemap = skyCube
            val skyCubeLevels = maxMipLevels(skyCube.width, skyCube.height)
            check(skyCube.target == Texture.Sampler.SAMPLER_CUBEMAP && skyCube.levels == skyCubeLevels) {
                "Unexpected sky cubemap levels=${skyCube.levels} (expected $skyCubeLevels), target=${skyCube.target}"
            }

            val reflCube = sf.run(skyCube)
            reflCubemap = reflCube
            check(reflCube.target == Texture.Sampler.SAMPLER_CUBEMAP) {
                "Unexpected reflection cubemap target=${reflCube.target}"
            }

            // Clean up intermediate prefilter resources & equirect source immediately
            runCatching { sf.destroy() }
            runCatching { e2c.destroy() }
            runCatching { ctx.destroy() }
            runCatching { engine.destroyTexture(tex) }
            specFilter = null
            equirectToCube = null
            prefilterCtx = null
            equirect = null

            val ibl = IndirectLight.Builder()
                .reflections(reflCube)
                .irradiance(2, irradianceSh)
                .intensity(iblIntensity)
                .build(engine)

            val sky = Skybox.Builder()
                .environment(skyCube)
                .showSun(showSun)
                .intensity(skyboxIntensity)
                .build(engine)

            EnvironmentBundle(
                skybox = sky,
                indirectLight = ibl,
                skyboxCubemap = skyCube,
                reflectionCubemap = reflCube,
            )
        }

        return result.getOrElse { err ->
            Log.w(TAG, "HDR IBL prefiltering unavailable; falling back to SH IBL", err)
            runCatching { specFilter?.destroy() }
            runCatching { equirectToCube?.destroy() }
            runCatching { prefilterCtx?.destroy() }
            runCatching { equirect?.let { engine.destroyTexture(it) } }
            runCatching { reflCubemap?.let { engine.destroyTexture(it) } }
            runCatching { skyCubemap?.let { engine.destroyTexture(it) } }
            createFallbackBundle(engine, irradianceSh, iblIntensity)
        }
    }

    private fun createFallbackBundle(
        engine: Engine,
        irradianceSh: FloatArray,
        iblIntensity: Float,
    ): EnvironmentBundle {
        val fallbackIbl = IndirectLight.Builder()
            .irradiance(2, irradianceSh)
            .intensity(iblIntensity)
            .build(engine)
        val fallbackSky = Skybox.Builder()
            .color(0.06f, 0.10f, 0.18f, 1.0f)
            .build(engine)
        return EnvironmentBundle(
            skybox = fallbackSky,
            indirectLight = fallbackIbl,
            skyboxCubemap = null,
            reflectionCubemap = null,
        )
    }

    private fun sampleGoldenHourArenaHdr(dx: Float, dy: Float, dz: Float, out: FloatArray) {
        // Golden-hour key sun matching directional light (-0.40, -0.72, -0.56) -> sun dir = (0.40, 0.72, 0.56)
        val sunLen = sqrt(0.40f * 0.40f + 0.72f * 0.72f + 0.56f * 0.56f)
        val sx = 0.40f / sunLen
        val sy = 0.72f / sunLen
        val sz = 0.56f / sunLen
        val sunDot = max(0f, dx * sx + dy * sy + dz * sz)

        var r: Float
        var g: Float
        var b: Float
        if (dy >= 0f) {
            // Sky gradient: warm peach-amber horizon -> cerulean-cobalt zenith
            val t = dy.pow(0.55f)
            r = lerp(1.38f, 0.14f, t)
            g = lerp(0.84f, 0.38f, t)
            b = lerp(0.62f, 0.96f, t)
            // Soft sunset cloud wave ribbons
            val cloud = (sin(dx * 5.5f + dz * 3.8f) * 0.5f + 0.5f) *
                (sin(dz * 7.2f - dx * 2.4f) * 0.5f + 0.5f) *
                exp(-((dy - 0.24f) * 4.5f).let { it * it })
            r += cloud * 0.95f
            g += cloud * 0.62f
            b += cloud * 0.48f
        } else {
            // Ground valley bounce (warm stone & turquoise river reflection)
            val t = (-dy).pow(0.65f)
            r = lerp(0.95f, 0.18f, t)
            g = lerp(0.65f, 0.24f, t)
            b = lerp(0.52f, 0.26f, t)
        }

        // Warm Mie sun aureole + blazing HDR specular solar disc
        val halo = sunDot.pow(8f) * 1.35f
        val disc = sunDot.pow(96f) * 14.0f
        r += halo * 1.15f + disc * 1.0f
        g += halo * 0.72f + disc * 0.86f
        b += halo * 0.38f + disc * 0.62f

        out[0] = r
        out[1] = g
        out[2] = b
    }

    private fun sampleStudioSoftboxHdr(dx: Float, dy: Float, dz: Float, out: FloatArray) {
        // Obsidian-midnight atmospheric studio gradient (never flat pitch black)
        val t = ((dy + 1f) * 0.5f).coerceIn(0f, 1f)
        var r = lerp(0.05f, 0.14f, t)
        var g = lerp(0.06f, 0.18f, t)
        var b = lerp(0.11f, 0.30f, t)

        // Overhead warm-white softbox panel (gives clean anisotropic hair & armor highlights)
        val topDot = max(0f, dx * 0.35f + dy * 0.84f + dz * 0.42f)
        val topBox = topDot.pow(10f) * 6.5f + topDot.pow(40f) * 6.0f
        r += topBox * 1.0f
        g += topBox * 0.96f
        b += topBox * 0.90f

        // Left cool cyber-cyan vertical rim strip (carves dark fabric silhouettes)
        val cyanDot = max(0f, -dx * 0.84f + dy * 0.18f - dz * 0.50f)
        val cyanStrip = cyanDot.pow(12f) * 5.2f
        r += cyanStrip * 0.18f
        g += cyanStrip * 0.85f
        b += cyanStrip * 1.10f

        // Right warm crimson-amber accent strip (anime combat contrast)
        val warmDot = max(0f, dx * 0.82f - dy * 0.10f - dz * 0.56f)
        val warmStrip = warmDot.pow(12f) * 4.4f
        r += warmStrip * 1.15f
        g += warmStrip * 0.34f
        b += warmStrip * 0.36f

        out[0] = r
        out[1] = g
        out[2] = b
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** Pure-Kotlin IEEE-754 float32 -> float16 bit conversion (safe for minSdk 24). */
    private fun floatToHalfBits(value: Float): Short {
        val fbits = java.lang.Float.floatToRawIntBits(value)
        val sign = (fbits ushr 16) and 0x8000
        var valBits = (fbits and 0x7FFFFFFF) + 0x1000
        if (valBits >= 0x47800000) {
            return if ((fbits and 0x7FFFFFFF) >= 0x47800000) {
                if (valBits < 0x7F800000) (sign or 0x7C00).toShort()
                else (sign or 0x7C00 or ((fbits and 0x007FFFFF) ushr 13)).toShort()
            } else {
                (sign or 0x7BFF).toShort()
            }
        }
        if (valBits >= 0x38800000) {
            return (sign or ((valBits - 0x38000000) ushr 13)).toShort()
        }
        if (valBits < 0x33000000) {
            return sign.toShort()
        }
        valBits = (fbits and 0x7FFFFFFF) ushr 23
        return (sign or (((fbits and 0x007FFFFF) or 0x00800000) + (0x800000 ushr (valBits - 102)) ushr (126 - valBits))).toShort()
    }
}
