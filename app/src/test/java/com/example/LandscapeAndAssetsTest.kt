package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.GameCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LandscapeAndAssetsTest {

    @Test
    fun `main activity enforces sensor landscape orientation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0,
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            info.screenOrientation,
        )
    }

    @Test
    fun `app name matches Anime Legends`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Anime Legends", context.getString(R.string.app_name))
    }

    private fun readGlbJson(context: Context, assetPath: String): org.json.JSONObject {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        assertEquals("Invalid GLB magic in $assetPath", 0x46546C67, magic)
        val version = buf.int
        assertEquals("Expected glTF v2 in $assetPath", 2, version)
        buf.int // total length
        val jsonChunkLen = buf.int
        val jsonChunkType = buf.int
        assertEquals("Expected JSON chunk in $assetPath", 0x4E4F534A, jsonChunkType)
        val jsonBytes = ByteArray(jsonChunkLen)
        buf.get(jsonBytes)
        return org.json.JSONObject(String(jsonBytes, Charsets.UTF_8).trimEnd('\u0000', ' '))
    }

    @Test
    fun `all 3d arenas and 6 fighter rigs exist in assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Expected 3 playable 3D arena maps", 3, GameCatalog.arenas.size)

        val templeJson = readGlbJson(context, GameCatalog.arenaMapPath)
        assertTrue(
            "Sakura Sky Citadel should separate ArenaRoot and SkyDome meshes",
            templeJson.getJSONArray("meshes").length() >= 2,
        )
        assertTrue(
            "Sakura Sky Citadel should embed >= 50 PBR Albedo+Normal+ORM textures",
            templeJson.getJSONArray("textures").length() >= 50,
        )
        assertTrue(
            "Sakura Sky Citadel should expose multi-material primitives (plaza, water, foliage, roofs, cliffs)",
            templeJson.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives").length() >= 15,
        )
        assertTrue(
            "Sakura Sky Citadel SkyDome mesh should exist as separate node",
            templeJson.getJSONArray("nodes").toString().contains("SkyDome"),
        )

        val palaceJson = readGlbJson(context, GameCatalog.arenaById("chinese_palace").assetPath)
        assertTrue("Imperial Palace Hall must contain meshes", palaceJson.getJSONArray("meshes").length() >= 2)
        assertTrue(
            "Imperial Palace Hall SkyDome must exist as separate node",
            palaceJson.getJSONArray("nodes").toString().contains("SkyDome"),
        )

        val metroJson = readGlbJson(context, GameCatalog.arenaById("metro_skyline").assetPath)
        assertTrue("Anime Metro Skyline must contain skyscraper meshes", metroJson.getJSONArray("meshes").length() >= 3)
        assertTrue(
            "Anime Metro Skyline must embed facade & window textures",
            metroJson.getJSONArray("textures").length() >= 5,
        )
        assertTrue(
            "Anime Metro Skyline SkyDome must exist as separate node",
            metroJson.getJSONArray("nodes").toString().contains("SkyDome"),
        )

        assertEquals("Expected 6 selectable hero fighters", 6, GameCatalog.fighters.size)

        val bundledFifteenClipIds = setOf("kairo", "ryujin", "soren")
        GameCatalog.fighters.forEach { fighter ->
            val json = readGlbJson(context, fighter.rigAssetPath)
            assertTrue("${fighter.name} must contain at least 1 mesh", json.getJSONArray("meshes").length() >= 1)
            assertTrue("${fighter.name} must contain materials", json.getJSONArray("materials").length() >= 1)

            if (fighter.id in bundledFifteenClipIds) {
                val skins = json.getJSONArray("skins")
                assertEquals("${fighter.name} must have a vertex-skinned rig", 1, skins.length())
                assertEquals(
                    "${fighter.name} must expose 23 skeletal bones",
                    23,
                    skins.getJSONObject(0).getJSONArray("joints").length(),
                )
                val anims = json.getJSONArray("animations")
                assertEquals(
                    "${fighter.name} must contain 15 skeletal animation clips",
                    15,
                    anims.length(),
                )
                assertEquals(
                    "${fighter.name} clip 9 must be 'landing'",
                    "landing",
                    anims.getJSONObject(9).getString("name"),
                )
                assertTrue(
                    "${fighter.name} must embed >= 16 PBR Albedo+Normal+ORM textures",
                    json.getJSONArray("textures").length() >= 16,
                )

                // Verify boot sole lowest POSITION minY sits strictly flush on y = 0.000m and TANGENT exists
                val accessors = json.getJSONArray("accessors")
                val primitives = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
                var minY = Float.MAX_VALUE
                for (i in 0 until primitives.length()) {
                    val attrs = primitives.getJSONObject(i).getJSONObject("attributes")
                    assertTrue(
                        "${fighter.name} primitive $i must include TANGENT for normal mapping",
                        attrs.has("TANGENT"),
                    )
                    val posAccIdx = attrs.getInt("POSITION")
                    val minArr = accessors.getJSONObject(posAccIdx).getJSONArray("min")
                    val primMinY = minArr.getDouble(1).toFloat()
                    if (primMinY < minY) minY = primMinY
                }
                assertEquals(
                    "${fighter.name} rest pose soles must ground at y = 0.0",
                    0f,
                    minY,
                    0.005f,
                )
            } else if (fighter.id == "haruka") {
                assertEquals("Haruka must keep her 1 isolated animation clip", 1, json.getJSONArray("animations").length())
                assertEquals("Haruka must expose 1 clean isolated skin", 1, json.getJSONArray("skins").length())
            }
        }
    }

    @Test
    fun `app routes initialize without cyclic class init error`() {
        assertEquals("home", com.example.ui.navigation.AppRoute.Home.route)
        assertTrue(
            com.example.ui.navigation.AppRoute.topLevelRoutes.containsAll(
                listOf("home", "roster", "profile", "settings"),
            ),
        )
    }

    @Test
    fun `glb validator accepts active arena, fighter, and prop assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val propPaths = listOf(
            "props/studio_pedestal.glb",
            "props/vfx_slash.glb",
            "props/vfx_ring.glb",
            "props/vfx_shield.glb",
            "props/vfx_aura.glb",
        )
        val paths = GameCatalog.arenas.map { it.assetPath } +
            GameCatalog.fighters.map { it.rigAssetPath } +
            propPaths
        paths.forEach { path ->
            val bytes = context.assets.open(path).use { it.readBytes() }
            val result = com.example.engine.FilamentRuntime.validateGlbBytes(bytes, path)
            assertTrue("Expected valid GLB for $path: ${result.exceptionOrNull()}", result.isSuccess)
        }
    }

    @Test
    fun `unused legacy glb assets are cleaned up from apk`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val envFiles = context.assets.list("environments")?.toList().orEmpty()
        val modelFiles = context.assets.list("models")?.toList().orEmpty()
        val propFiles = context.assets.list("props")?.toList().orEmpty()
        assertEquals(
            setOf("ancient_sky_temple.glb", "chinese_palace_hall.glb", "anime_metro_skyline.glb"),
            envFiles.toSet(),
        )
        assertEquals(
            setOf(
                "kairo_flame_warrior.glb",
                "ryujin_storm_warrior.glb",
                "soren_vanguard.glb",
                "hina_sakura_blade.glb",
                "haruka_mecha_valkyrie.glb",
                "aiko_school_striker.glb",
            ),
            modelFiles.toSet(),
        )
        assertEquals(
            setOf(
                "studio_pedestal.glb",
                "vfx_slash.glb",
                "vfx_ring.glb",
                "vfx_shield.glb",
                "vfx_aura.glb",
            ),
            propFiles.toSet(),
        )
    }

    @Test
    fun `glb validator rejects truncated, invalid magic, wrong version, and length mismatch`() {
        // Truncated
        assertTrue(
            com.example.engine.FilamentRuntime.validateGlbBytes(ByteArray(8), "truncated").isFailure,
        )

        // Bad magic
        val badMagic = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(0x12345678).putInt(2).putInt(24).putInt(4).putInt(0x4E4F534A).array()
        assertTrue(
            com.example.engine.FilamentRuntime.validateGlbBytes(badMagic, "bad_magic").isFailure,
        )

        // Unsupported version 1
        val badVersion = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(1).putInt(24).putInt(4).putInt(0x4E4F534A).array()
        assertTrue(
            com.example.engine.FilamentRuntime.validateGlbBytes(badVersion, "bad_version").isFailure,
        )

        // Declared length exceeds actual buffer length
        val badLength = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67).putInt(2).putInt(128).putInt(4).putInt(0x4E4F534A).array()
        assertTrue(
            com.example.engine.FilamentRuntime.validateGlbBytes(badLength, "bad_length").isFailure,
        )
    }
}
