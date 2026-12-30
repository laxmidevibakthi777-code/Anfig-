package com.example.engine

import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.FighterElement
import com.example.data.GameCatalog
import com.example.data.GameSettings
import com.example.data.GraphicsPreset
import com.example.game.AnimState
import com.example.game.ArenaWorld
import com.example.game.AttackKind
import com.example.game.CombatCommand
import com.example.game.CombatHudSnapshot
import com.example.game.CombatSimulation
import com.example.game.FighterCombatState
import com.example.game.FighterSim
import com.example.game.OpponentMode
import com.example.multiplayer.AuthoritativeMatchSnapshot
import com.example.multiplayer.RemoteFighterSnapshot
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class ArenaCameraMode(val label: String) {
    FIGHT("CAM"),
    CHASE("CHASE"),
    OVERVIEW("MAP"),
}

enum class ArenaActionCommand {
    NONE,
    ATTACK,
    KICK,
    CHARGED_RELEASE,
    SPECIAL,
    ULTIMATE,
    SHIELD,
}

data class ArenaInputState(
    val moveX: Float = 0f,
    val moveZ: Float = 0f,
    val isBlocking: Boolean = false,
    val isSprinting: Boolean = false,
    val isChargingAttack: Boolean = false,
    val jumpToken: Int = 0,
    val dodgeToken: Int = 0,
    val shieldToken: Int = 0,
    val actionCommand: ArenaActionCommand = ArenaActionCommand.NONE,
    val actionToken: Int = 0,
    val cameraOrbitYawDeg: Float = 0f,
    val cameraOrbitPitchDeg: Float = 0f,
)

data class ArenaTelemetry(
    val fps: Int = 0,
    val frameTimeMs: Float = 0f,
    val hud: CombatHudSnapshot = CombatHudSnapshot(),
)

@Composable
fun ArenaFilamentViewport(
    player1AssetPath: String,
    player2AssetPath: String,
    settings: GameSettings,
    cameraMode: ArenaCameraMode,
    opponentMode: OpponentMode,
    inputState: ArenaInputState,
    rematchToken: Int,
    onTelemetry: (ArenaTelemetry) -> Unit,
    onReady: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
    p1FighterId: String = "kairo",
    p2FighterId: String = "ryujin",
    arenaMapPath: String = GameCatalog.arenaMapPath,
    arenaId: String = GameCatalog.defaultArenaId,
    onlineSnapshot: AuthoritativeMatchSnapshot? = null,
    localSlot: Int = 1,
    onOnlineInput: ((Float, Float, Boolean, Boolean, Int, Int, Int, ArenaActionCommand, Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val choreographer = remember { Choreographer.getInstance() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestOnError by rememberUpdatedState(onError)

    val latestInput by rememberUpdatedState(inputState)
    val latestCameraMode by rememberUpdatedState(cameraMode)
    val latestOpponentMode by rememberUpdatedState(opponentMode)
    val latestTargetFps by rememberUpdatedState(if (settings.batterySaver) minOf(settings.targetFps, 30) else settings.targetFps)
    val latestOnTelemetry by rememberUpdatedState(onTelemetry)
    val latestOnlineSnapshot by rememberUpdatedState(onlineSnapshot)
    val latestLocalSlot by rememberUpdatedState(localSlot)
    val latestOnOnlineInput by rememberUpdatedState(onOnlineInput)

    var holderRef by remember { mutableStateOf<ArenaFilamentHolder?>(null) }
    var isDisposed by remember { mutableStateOf(false) }
    var errorReported by remember { mutableStateOf(false) }

    val reportError: (String) -> Unit = remember {
        { msg ->
            if (!errorReported && !isDisposed) {
                errorReported = true
                mainHandler.post {
                    if (!isDisposed) {
                        latestOnError(msg)
                    }
                }
            }
        }
    }

    var preloadedBuffers by remember { mutableStateOf<ArenaPreloadedPayload?>(null) }
    LaunchedEffect(player1AssetPath, player2AssetPath, arenaMapPath) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val arena = context.assets.open(arenaMapPath).use { it.readBytes() }
                val p1 = context.assets.open(player1AssetPath).use { it.readBytes() }
                val p2 = context.assets.open(player2AssetPath).use { it.readBytes() }
                val vfxSlash = runCatching { context.assets.open("props/vfx_slash.glb").use { it.readBytes() } }.getOrNull()
                val vfxRing = runCatching { context.assets.open("props/vfx_ring.glb").use { it.readBytes() } }.getOrNull()
                val vfxShield = runCatching { context.assets.open("props/vfx_shield.glb").use { it.readBytes() } }.getOrNull()
                val vfxAura = runCatching { context.assets.open("props/vfx_aura.glb").use { it.readBytes() } }.getOrNull()
                ArenaPreloadedPayload(arena, arenaMapPath, arenaId, p1, p2, vfxSlash, vfxRing, vfxShield, vfxAura)
            }
        }
        loaded.onSuccess { preloadedBuffers = it }
            .onFailure { err ->
                Log.e(TAG, "Failed to read GLB assets from APK", err)
                onError("Failed to read 3D arena/fighter GLB assets: ${err.message}")
            }
    }

    LaunchedEffect(holderRef, preloadedBuffers, p1FighterId, p2FighterId) {
        val holder = holderRef ?: return@LaunchedEffect
        val payload = preloadedBuffers ?: return@LaunchedEffect
        runCatching {
            holder.loadAssets(
                arenaBytes = payload.arena,
                arenaLabel = payload.arenaLabel,
                arenaId = payload.arenaId,
                p1Bytes = payload.p1,
                p1Label = player1AssetPath,
                p1FighterId = p1FighterId,
                p2Bytes = payload.p2,
                p2Label = player2AssetPath,
                p2FighterId = p2FighterId,
                vfxSlashBytes = payload.vfxSlash,
                vfxRingBytes = payload.vfxRing,
                vfxShieldBytes = payload.vfxShield,
                vfxAuraBytes = payload.vfxAura,
            )
            // Release raw GLB byte arrays immediately after GPU upload
            preloadedBuffers = null
            onReady()
        }.onFailure { err ->
            preloadedBuffers = null
            Log.e(TAG, "Failed to load GLB scene into Filament", err)
            onError("Failed to load GLB scene into Filament: ${err.message}")
        }
    }

    LaunchedEffect(holderRef, settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver) {
        holderRef?.applyPreset(settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver)
    }

    LaunchedEffect(holderRef, rematchToken) {
        if (rematchToken > 0) {
            holderRef?.resetMatch()
        }
    }

    var isPaused by remember { mutableStateOf(false) }

    val frameCallback = remember {
        object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (isDisposed || isPaused || errorReported) return
                holderRef?.tickAndRender(
                    frameTimeNanos = frameTimeNanos,
                    input = latestInput,
                    cameraMode = latestCameraMode,
                    opponentMode = latestOpponentMode,
                    targetFps = latestTargetFps,
                    onlineSnapshot = latestOnlineSnapshot,
                    localSlot = latestLocalSlot,
                    onOnlineInput = latestOnOnlineInput,
                    onTelemetry = latestOnTelemetry,
                )
                if (!isDisposed && !isPaused && !errorReported) {
                    choreographer.postFrameCallback(this)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        isDisposed = false
        val ok = runCatching { FilamentRuntime.ensureInitialized() }
            .onFailure { onError("Filament native initialization failed: ${it.message}") }
            .isSuccess
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isPaused = false
                    if (ok && !isDisposed) {
                        choreographer.removeFrameCallback(frameCallback)
                        choreographer.postFrameCallback(frameCallback)
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isPaused = true
                    choreographer.removeFrameCallback(frameCallback)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (ok && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            choreographer.postFrameCallback(frameCallback)
        }
        onDispose {
            isDisposed = true
            lifecycleOwner.lifecycle.removeObserver(observer)
            choreographer.removeFrameCallback(frameCallback)
            holderRef?.destroy()
            holderRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).apply {
                val holder = runCatching {
                    // Synchronously load Filament + Gltfio + Utils before instantiating Engine/AssetLoader
                    FilamentRuntime.ensureInitialized()
                    ArenaFilamentHolder(ctx, this, onRenderError = reportError).also { h ->
                        h.applyPreset(settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver)
                    }
                }.onFailure { err ->
                    Log.e(TAG, "Unable to create Filament 3D arena engine", err)
                    post { reportError("Unable to create Filament 3D arena engine: ${err.message}") }
                }.getOrNull()
                holderRef = holder
            }
        },
    )
}

private const val TAG = "ArenaFilamentEngine"

private class ArenaPreloadedPayload(
    val arena: ByteArray,
    val arenaLabel: String,
    val arenaId: String,
    val p1: ByteArray,
    val p2: ByteArray,
    val vfxSlash: ByteArray?,
    val vfxRing: ByteArray?,
    val vfxShield: ByteArray?,
    val vfxAura: ByteArray?,
)

private data class FighterVisualTransform(
    val scale: Float = 1f,
    val groundOffset: Float = 0f,
    val rawCenterX: Float = 0f,
    val rawCenterZ: Float = 0f,
)

private class ArenaFilamentHolder(
    private val context: Context,
    private val surfaceView: SurfaceView,
    private val onRenderError: (String) -> Unit = {},
) {
    private val displayManager: DisplayManager? =
        context.getSystemService(DisplayManager::class.java)
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val cameraEntity: Int
    private val camera: Camera
    private val materialProvider: UbershaderProvider
    private val assetLoader: AssetLoader
    private val resourceLoader: ResourceLoader

    private val sim = CombatSimulation()

    private var swapChain: SwapChain? = null
    private var envBundle: HdrEnvironmentBuilder.EnvironmentBundle? = null
    private var colorGrading: ColorGrading? = null
    private var lightEntities: IntArray = intArrayOf()

    private var arenaAsset: FilamentAsset? = null
    private var p1Asset: FilamentAsset? = null
    private var p2Asset: FilamentAsset? = null
    private var p1Transform = FighterVisualTransform()
    private var p2Transform = FighterVisualTransform()

    private class VfxSlot {
        var slashAsset: FilamentAsset? = null
        var ringAsset: FilamentAsset? = null
        var shieldAsset: FilamentAsset? = null
        var auraAsset: FilamentAsset? = null
        var slashVisible = false
        var ringVisible = false
        var shieldVisible = false
        var auraVisible = false
        var ringTimer = 0f
        var ringX = 0f
        var ringY = 0f
        var ringZ = 0f
    }

    private val p1Vfx = VfxSlot()
    private val p2Vfx = VfxSlot()
    private var impactRingAsset: FilamentAsset? = null
    private var impactRingVisible = false
    private var impactRingTimer = 0f
    private var impactRingX = 0f
    private var impactRingY = 0f
    private var impactRingZ = 0f
    private var lastProcessedVfxHitId = 0L

    private var destroyed = false
    private var viewportReady = false
    private var renderErrorReported = false

    private var lastJumpToken = 0
    private var lastDodgeToken = 0
    private var lastShieldToken = 0
    private var lastActionToken = 0
    private var animTimeSec = 0f

    // Smooth per-fighter animation blend state (prevents snapping between poses)
    private val p1Anim = AnimBlendState()
    private val p2Anim = AnimBlendState()

    // Smooth 3D landscape camera state
    private var camX = 0f
    private var camY = 3.2f
    private var camZ = 10.6f
    private var targetX = 0f
    private var targetY = 1.25f
    private var targetZ = -0.8f
    private var viewportAspect = 16f / 9f
    private var viewportVFov = 44f

    // Timing & HUD throttle
    private var lastRenderNanos = 0L
    private var fpsWindowStart = 0L
    private var fpsCount = 0
    private var lastMeasuredFps = 0
    private var hudEmitAccum = 0f
    private var onlineInputAccum = 0f
    private var lastEmittedHitId = 0L
    private var lastSentOnlineActionToken = -1
    private var lastSentOnlineJumpToken = -1
    private var lastSentOnlineDodgeToken = -1
    private var lastSentOnlineShieldToken = -1

    private val mat4 = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val projMat = FloatArray(16)
    private val vpMat = FloatArray(16)
    private val clipVec = FloatArray(4)

    private class AnimBlendState {
        var currentClip = 0
        var prevClip = 0
        var prevTime = 0f
        var lastPlayTime = 0f
        var blendTimer = 0f
        var stateElapsed = 0f
        var lastAnimState: AnimState = AnimState.IDLE
        var lastAttackKind: AttackKind = AttackKind.NONE
    }

    init {
        var step = "FilamentRuntime.ensureInitialized"
        var createdEngine: Engine? = null
        var createdRenderer: Renderer? = null
        var createdScene: Scene? = null
        var createdView: View? = null
        var createdCamEntity = 0
        var createdMatProvider: UbershaderProvider? = null
        var createdAssetLoader: AssetLoader? = null
        var createdResourceLoader: ResourceLoader? = null
        try {
            FilamentRuntime.ensureInitialized()
            step = "Engine.create"
            createdEngine = FilamentRuntime.createEngineSafely()
            step = "Engine.createRenderer"
            createdRenderer = createdEngine.createRenderer()
            step = "Engine.createScene"
            createdScene = createdEngine.createScene()
            step = "Engine.createView"
            createdView = createdEngine.createView()
            step = "Engine.createCamera"
            createdCamEntity = EntityManager.get().create()
            val createdCamera = createdEngine.createCamera(createdCamEntity)
            step = "UbershaderProvider"
            createdMatProvider = UbershaderProvider(createdEngine)
            step = "AssetLoader"
            createdAssetLoader = AssetLoader(createdEngine, createdMatProvider, EntityManager.get())
            step = "ResourceLoader"
            createdResourceLoader = ResourceLoader(createdEngine, /* normalizeSkinningWeights = */ true)

            engine = createdEngine
            renderer = createdRenderer
            scene = createdScene
            view = createdView
            cameraEntity = createdCamEntity
            camera = createdCamera
            materialProvider = createdMatProvider
            assetLoader = createdAssetLoader
            resourceLoader = createdResourceLoader

            step = "configureViewAndCamera"
            view.scene = scene
            view.camera = camera
            camera.setExposure(16.0f, 1.0f / 125.0f, 100.0f)
            // Establish a valid landscape projection with far plane covering the 98m sky dome
            camera.setProjection(44.0, 16.0 / 9.0, 0.25, 160.0, Camera.Fov.VERTICAL)
            camera.lookAt(
                camX.toDouble(), camY.toDouble(), camZ.toDouble(),
                targetX.toDouble(), targetY.toDouble(), targetZ.toDouble(),
                0.0, 1.0, 0.0,
            )

            step = "setupLightingAndAtmosphere"
            setupLightingAndAtmosphere()

            step = "uiHelper.attachTo"
            uiHelper.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    if (destroyed || !surface.isValid) return
                    runCatching {
                        val oldSwapChain = swapChain
                        swapChain = null
                        if (oldSwapChain != null) {
                            engine.flushAndWait()
                            engine.destroySwapChain(oldSwapChain)
                        }
                        swapChain = engine.createSwapChain(surface)
                        if (view.viewport.width > 0 && view.viewport.height > 0) {
                            viewportReady = true
                        }
                        val display: Display? =
                            surfaceView.display ?: displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
                        if (display != null) {
                            displayHelper.attach(renderer, display)
                        } else {
                            Log.w(TAG, "Display unavailable during onNativeWindowChanged; skipping DisplayHelper attach")
                        }
                    }.onFailure { err ->
                        Log.e(TAG, "Failed to attach SwapChain to Surface", err)
                    }
                }

                override fun onDetachedFromSurface() {
                    viewportReady = false
                    displayHelper.detach()
                    val oldSwapChain = swapChain
                    swapChain = null
                    if (oldSwapChain != null && !destroyed) {
                        runCatching {
                            engine.flushAndWait()
                            engine.destroySwapChain(oldSwapChain)
                        }.onFailure { err ->
                            Log.w(TAG, "Error destroying SwapChain on detach", err)
                        }
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed || width <= 0 || height <= 0) return
                    view.viewport = Viewport(0, 0, width, height)
                    viewportReady = true
                    val aspect = width.toDouble() / height.toDouble()
                    val vFov = if (aspect > 1.6) 44.0 else 48.0
                    viewportAspect = aspect.toFloat()
                    viewportVFov = vFov.toFloat()
                    camera.setProjection(vFov, aspect, 0.25, 160.0, Camera.Fov.VERTICAL)
                }
            }
            uiHelper.attachTo(surfaceView)
            Log.i(TAG, "ArenaFilamentHolder initialized successfully")
        } catch (err: Throwable) {
            Log.e(TAG, "ArenaFilamentHolder init failed at step '$step'", err)
            runCatching { uiHelper.detach() }
            runCatching { displayHelper.detach() }
            runCatching { createdEngine?.flushAndWait() }
            runCatching { createdResourceLoader?.destroy() }
            runCatching { createdAssetLoader?.destroy() }
            runCatching { createdMatProvider?.destroyMaterials() }
            runCatching { createdMatProvider?.destroy() }
            runCatching { if (createdRenderer != null) createdEngine?.destroyRenderer(createdRenderer) }
            runCatching { if (createdView != null) createdEngine?.destroyView(createdView) }
            runCatching { if (createdScene != null) createdEngine?.destroyScene(createdScene) }
            runCatching {
                if (createdCamEntity != 0) {
                    createdEngine?.destroyCameraComponent(createdCamEntity)
                    EntityManager.get().destroy(createdCamEntity)
                }
            }
            runCatching { createdEngine?.destroy() }
            throw IllegalStateException("Init failed at $step: ${err.message}", err)
        }
    }


    private fun setupLightingAndAtmosphere() {
        // Filmic ACES ColorGrading for rich highlights, sculpted shadows & vivid material separation
        colorGrading = runCatching {
            ColorGrading.Builder()
                .toneMapping(ColorGrading.ToneMapping.ACES)
                .contrast(1.09f)
                .vibrance(1.16f)
                .saturation(1.08f)
                .build(engine)
                .also { view.colorGrading = it }
        }.onFailure { err ->
            Log.w(TAG, "ACES ColorGrading setup failed; continuing with default", err)
        }.getOrNull()

        // GPU-prefiltered golden-hour HDR skybox & specular reflection cubemap IBL
        val bundle = HdrEnvironmentBuilder.createArenaEnvironment(engine)
        envBundle = bundle
        scene.skybox = bundle.skybox
        scene.indirectLight = bundle.indirectLight

        // Warm golden-hour atmospheric valley aerial perspective (fades cleanly before the 98m sky dome)
        runCatching {
            view.fogOptions = View.FogOptions().apply {
                enabled = true
                distance = 26.0f
                cutOffDistance = 88.0f
                maximumOpacity = 0.50f
                height = 7.5f
                heightFalloff = 0.14f
                color = floatArrayOf(0.84f, 0.72f, 0.64f)
                density = 0.017f
                inScatteringStart = 20.0f
                inScatteringSize = 18.0f
            }
        }.onFailure { err ->
            Log.w(TAG, "FogOptions unavailable; continuing without distance fog", err)
        }

        // Golden-hour 2-cascade key sunlight matching HDR solar azimuth (-0.40, -0.72, -0.56)
        val key = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.93f, 0.80f)
            .intensity(132_000f)
            .direction(-0.40f, -0.72f, -0.56f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 1024
                    shadowCascades = 1
                    shadowFar = 45.0f
                    stable = true
                    constantBias = 0.008f
                    normalBias = 0.018f
                    screenSpaceContactShadows = false
                },
            )
            .build(engine, key)

        // Cool twilight cyan rim light separating character silhouettes against citadel stone
        val cyanRim = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.42f, 0.86f, 1.0f)
            .intensity(50_000f)
            .direction(0.76f, -0.26f, 0.58f)
            .castShadows(false)
            .build(engine, cyanRim)

        // Warm amber plaza bounce light from below-left
        val warmRim = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.62f, 0.36f)
            .intensity(36_000f)
            .direction(-0.72f, -0.20f, 0.66f)
            .castShadows(false)
            .build(engine, warmRim)

        lightEntities = intArrayOf(key, cyanRim, warmRim)
        lightEntities.forEach { scene.addEntity(it) }
    }

    fun applyPreset(
        preset: GraphicsPreset,
        dynamicResolution: Boolean,
        batterySaver: Boolean = false,
    ) {
        if (destroyed) return
        val effectivePreset = if (batterySaver) GraphicsPreset.LOW else preset
        val useDynamicRes = dynamicResolution || batterySaver
        when (effectivePreset) {
            GraphicsPreset.LOW -> {
                runCatching { view.antiAliasing = View.AntiAliasing.NONE }
                runCatching { view.isShadowingEnabled = false }
                runCatching { view.sampleCount = 1 }
                runCatching { view.bloomOptions = view.bloomOptions.apply { enabled = false } }
                runCatching { view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false; ssctEnabled = false; bentNormals = false } }
                runCatching { view.screenSpaceReflectionsOptions = view.screenSpaceReflectionsOptions.apply { enabled = false } }
                runCatching { view.vignetteOptions = view.vignetteOptions.apply { enabled = false } }
                runCatching {
                    view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                        enabled = useDynamicRes
                        minScale = 0.65f
                        maxScale = 0.85f
                    }
                }
            }
            GraphicsPreset.MEDIUM -> {
                runCatching { view.antiAliasing = View.AntiAliasing.FXAA }
                runCatching { view.isShadowingEnabled = true }
                runCatching { view.shadowType = View.ShadowType.PCF }
                runCatching {
                    view.softShadowOptions = view.softShadowOptions.apply {
                        penumbraScale = 1.2f
                        penumbraRatioScale = 1.1f
                    }
                }
                runCatching { view.sampleCount = 1 }
                runCatching {
                    view.bloomOptions = view.bloomOptions.apply {
                        enabled = true
                        threshold = true
                        highlight = 0.90f
                        strength = 0.18f
                    }
                }
                // Disable SSR, SSCT, bent normals & AO on mobile GLES3 to avoid driver shader-compile crashes
                runCatching { view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false; ssctEnabled = false; bentNormals = false } }
                runCatching { view.screenSpaceReflectionsOptions = view.screenSpaceReflectionsOptions.apply { enabled = false } }
                runCatching { view.vignetteOptions = view.vignetteOptions.apply { enabled = false } }
                runCatching {
                    view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                        enabled = useDynamicRes
                        minScale = 0.75f
                        maxScale = 1.0f
                    }
                }
            }
            GraphicsPreset.HIGH -> {
                runCatching { view.antiAliasing = View.AntiAliasing.FXAA }
                runCatching { view.isShadowingEnabled = true }
                runCatching { view.shadowType = View.ShadowType.PCF }
                runCatching {
                    view.softShadowOptions = view.softShadowOptions.apply {
                        penumbraScale = 1.5f
                        penumbraRatioScale = 1.25f
                    }
                }
                runCatching { view.sampleCount = 1 }
                runCatching {
                    view.bloomOptions = view.bloomOptions.apply {
                        enabled = true
                        threshold = true
                        highlight = 0.86f
                        strength = 0.22f
                    }
                }
                // Keep HIGH visually rich while disabling SSR/SSCT/bentNormals that abort on Mali/Adreno/HyperOS drivers
                runCatching {
                    view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply {
                        enabled = true
                        quality = View.QualityLevel.LOW
                        bentNormals = false
                        radius = 0.36f
                        intensity = 0.85f
                        ssctEnabled = false
                    }
                }.onFailure { err ->
                    Log.w(TAG, "AmbientOcclusion unavailable; keeping disabled", err)
                }
                runCatching { view.screenSpaceReflectionsOptions = view.screenSpaceReflectionsOptions.apply { enabled = false } }
                runCatching {
                    view.vignetteOptions = view.vignetteOptions.apply {
                        enabled = true
                        midPoint = 0.62f
                        feather = 0.42f
                    }
                }
                runCatching {
                    view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply {
                        enabled = useDynamicRes
                        minScale = 0.85f
                        maxScale = 1.0f
                    }
                }
            }
        }
    }

    fun loadAssets(
        arenaBytes: ByteArray,
        arenaLabel: String,
        arenaId: String,
        p1Bytes: ByteArray,
        p1Label: String,
        p1FighterId: String,
        p2Bytes: ByteArray,
        p2Label: String,
        p2FighterId: String,
        vfxSlashBytes: ByteArray?,
        vfxRingBytes: ByteArray?,
        vfxShieldBytes: ByteArray?,
        vfxAuraBytes: ByteArray?,
    ) {
        if (destroyed) return
        FilamentRuntime.validateGlbBytes(arenaBytes, arenaLabel).getOrThrow()
        FilamentRuntime.validateGlbBytes(p1Bytes, p1Label).getOrThrow()
        FilamentRuntime.validateGlbBytes(p2Bytes, p2Label).getOrThrow()

        clearAssets()
        ArenaWorld.setActiveArena(arenaId)
        try {
            val arena = createAsset(arenaBytes, arenaLabel, addToScene = true)
            configureArenaShadows(arena)
            arenaAsset = arena

            val f1 = createAsset(p1Bytes, p1Label, addToScene = true)
            configureFighterShadows(f1)
            p1Asset = f1

            val f2 = createAsset(p2Bytes, p2Label, addToScene = true)
            configureFighterShadows(f2)
            p2Asset = f2

            p1Transform = computeVisualTransform(p1Asset)
            p2Transform = computeVisualTransform(p2Asset)

            // Load lightweight 3D combat VFX meshes (added to scene only while active)
            loadVfxProps(p1Vfx, p1FighterId, vfxSlashBytes, vfxRingBytes, vfxShieldBytes, vfxAuraBytes)
            loadVfxProps(p2Vfx, p2FighterId, vfxSlashBytes, vfxRingBytes, vfxShieldBytes, vfxAuraBytes)
            impactRingAsset = createOptionalProp(vfxRingBytes, "props/vfx_ring.glb")?.also {
                tintPropAsset(it, 1.0f, 0.78f, 0.28f, 0.85f, 1.0f, 0.65f, 0.18f)
            }

            resourceLoader.evictResourceData()
            sim.reset(p1FighterId, p2FighterId)
            syncFighterVisual(p1Asset, p1Transform, sim.p1, p1Anim, 0f)
            syncFighterVisual(p2Asset, p2Transform, sim.p2, p2Anim, 0f)
            Log.i(
                TAG,
                "Arena '$arenaId' loaded: map=${arenaAsset?.entities?.size ?: 0} ent, " +
                    "p1($p1FighterId)=${p1Asset?.entities?.size ?: 0} ent/${p1Asset?.instance?.animator?.animationCount ?: 0} clips, " +
                    "p2($p2FighterId)=${p2Asset?.entities?.size ?: 0} ent/${p2Asset?.instance?.animator?.animationCount ?: 0} clips",
            )
        } catch (err: Throwable) {
            clearAssets()
            throw err
        }
    }

    private fun configureArenaShadows(asset: FilamentAsset) {
        val rm = engine.renderableManager
        val skyEntity = asset.getFirstEntityByName("SkyDome")
        for (entity in asset.entities) {
            if (rm.hasComponent(entity)) {
                val inst = rm.getInstance(entity)
                val isSky = entity == skyEntity
                rm.setCastShadows(inst, !isSky)
                rm.setReceiveShadows(inst, !isSky)
                rm.setScreenSpaceContactShadows(inst, false)
            }
        }
    }

    private fun configureFighterShadows(asset: FilamentAsset) {
        val rm = engine.renderableManager
        for (entity in asset.entities) {
            if (rm.hasComponent(entity)) {
                val inst = rm.getInstance(entity)
                rm.setCastShadows(inst, true)
                rm.setReceiveShadows(inst, true)
                rm.setScreenSpaceContactShadows(inst, false)
            }
        }
    }

    private fun loadVfxProps(
        slot: VfxSlot,
        fighterId: String,
        slashBytes: ByteArray?,
        ringBytes: ByteArray?,
        shieldBytes: ByteArray?,
        auraBytes: ByteArray?,
    ) {
        val elem = GameCatalog.fighterById(fighterId).element
        val (r, g, b) = when (elem) {
            FighterElement.SOLAR -> Triple(1.0f, 0.36f, 0.14f)
            FighterElement.STORM -> Triple(0.18f, 0.88f, 1.0f)
            FighterElement.FROST -> Triple(0.42f, 0.88f, 1.0f)
        }
        slot.slashAsset = createOptionalProp(slashBytes, "props/vfx_slash.glb")?.also {
            tintPropAsset(it, r, g, b, 0.86f, r, g, b)
        }
        slot.ringAsset = createOptionalProp(ringBytes, "props/vfx_ring.glb")?.also {
            tintPropAsset(it, r, g, b, 0.78f, r, g, b)
        }
        slot.shieldAsset = createOptionalProp(shieldBytes, "props/vfx_shield.glb")?.also {
            tintPropAsset(it, r, g, b, 0.24f, r * 0.7f, g * 0.7f, b * 0.7f)
        }
        slot.auraAsset = createOptionalProp(auraBytes, "props/vfx_aura.glb")?.also {
            tintPropAsset(it, r, g, b, 0.40f, r, g, b)
        }
    }

    private fun createOptionalProp(bytes: ByteArray?, label: String): FilamentAsset? {
        val data = bytes ?: return null
        return runCatching {
            FilamentRuntime.validateGlbBytes(data, label).getOrThrow()
            createAsset(data, label, addToScene = false)
        }.onFailure { err ->
            Log.w(TAG, "Optional VFX prop '$label' skipped: ${err.message}")
        }.getOrNull()
    }

    private fun tintPropAsset(
        asset: FilamentAsset,
        br: Float, bg: Float, bb: Float, ba: Float,
        er: Float, eg: Float, eb: Float,
    ) {
        val rm = engine.renderableManager
        for (entity in asset.entities) {
            if (rm.hasComponent(entity)) {
                val inst = rm.getInstance(entity)
                val primCount = rm.getPrimitiveCount(inst)
                rm.setCastShadows(inst, false)
                rm.setReceiveShadows(inst, false)
                for (p in 0 until primCount) {
                    val mi = rm.getMaterialInstanceAt(inst, p)
                    runCatching { mi.setParameter("baseColorFactor", br, bg, bb, ba) }
                    runCatching { mi.setParameter("emissiveFactor", er, eg, eb) }
                }
            }
        }
    }

    fun resetMatch() {
        sim.reset()
        lastEmittedHitId = 0L
        lastProcessedVfxHitId = 0L
        impactRingTimer = 0f
        p1Vfx.ringTimer = 0f
        p2Vfx.ringTimer = 0f
        lastJumpToken = 0
        lastDodgeToken = 0
        lastShieldToken = 0
        lastActionToken = 0
        lastSentOnlineActionToken = -1
        lastSentOnlineJumpToken = -1
        lastSentOnlineDodgeToken = -1
        lastSentOnlineShieldToken = -1
        p1Anim.reset()
        p2Anim.reset()
        syncFighterVisual(p1Asset, p1Transform, sim.p1, p1Anim, 0f)
        syncFighterVisual(p2Asset, p2Transform, sim.p2, p2Anim, 0f)
        setVfxVisible(impactRingAsset, impactRingVisible, false).also { impactRingVisible = it }
        hideSlotVfx(p1Vfx)
        hideSlotVfx(p2Vfx)
    }

    private fun AnimBlendState.reset() {
        currentClip = 0
        prevClip = 0
        prevTime = 0f
        lastPlayTime = 0f
        blendTimer = 0f
        stateElapsed = 0f
        lastAnimState = AnimState.IDLE
        lastAttackKind = AttackKind.NONE
    }

    private fun computeVisualTransform(asset: FilamentAsset?): FighterVisualTransform {
        val a = asset ?: return FighterVisualTransform()
        val count = a.instance?.animator?.animationCount ?: 0
        // Bundled 15-clip rigs already match 1.88m hero scale & y = 0.000m soles
        if (count >= 15) return FighterVisualTransform()
        val box = a.boundingBox
        val cx = box.center[0]
        val cy = box.center[1]
        val cz = box.center[2]
        val hy = box.halfExtent[1].coerceAtLeast(0.10f)
        val normScale = (1.82f / (hy * 2f)).coerceIn(0.1f, 20f)
        val rawMinY = cy - hy
        return FighterVisualTransform(
            scale = normScale,
            groundOffset = -rawMinY * normScale,
            rawCenterX = cx,
            rawCenterZ = cz,
        )
    }

    private fun createAsset(bytes: ByteArray, label: String, addToScene: Boolean = true): FilamentAsset {
        val buf = ByteBuffer.allocateDirect(bytes.size).apply {
            order(ByteOrder.nativeOrder())
            put(bytes)
            rewind()
        }
        val asset = assetLoader.createAsset(buf)
            ?: throw IllegalStateException("Filament AssetLoader returned null for '$label'.")
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        if (addToScene) {
            scene.addEntities(asset.entities)
        }
        return asset
    }

    private fun destroyVfxSlot(slot: VfxSlot) {
        hideSlotVfx(slot)
        slot.slashAsset?.let { assetLoader.destroyAsset(it); slot.slashAsset = null }
        slot.ringAsset?.let { assetLoader.destroyAsset(it); slot.ringAsset = null }
        slot.shieldAsset?.let { assetLoader.destroyAsset(it); slot.shieldAsset = null }
        slot.auraAsset?.let { assetLoader.destroyAsset(it); slot.auraAsset = null }
    }

    private fun hideSlotVfx(slot: VfxSlot) {
        slot.slashVisible = setVfxVisible(slot.slashAsset, slot.slashVisible, false)
        slot.ringVisible = setVfxVisible(slot.ringAsset, slot.ringVisible, false)
        slot.shieldVisible = setVfxVisible(slot.shieldAsset, slot.shieldVisible, false)
        slot.auraVisible = setVfxVisible(slot.auraAsset, slot.auraVisible, false)
    }

    private fun setVfxVisible(asset: FilamentAsset?, currentlyVisible: Boolean, shouldShow: Boolean): Boolean {
        val a = asset ?: return false
        if (shouldShow && !currentlyVisible) {
            scene.addEntities(a.entities)
            return true
        } else if (!shouldShow && currentlyVisible) {
            scene.removeEntities(a.entities)
            return false
        }
        return currentlyVisible
    }

    private fun clearAssets() {
        destroyVfxSlot(p1Vfx)
        destroyVfxSlot(p2Vfx)
        impactRingVisible = setVfxVisible(impactRingAsset, impactRingVisible, false)
        impactRingAsset?.let { assetLoader.destroyAsset(it); impactRingAsset = null }
        arenaAsset?.let {
            scene.removeEntities(it.entities)
            assetLoader.destroyAsset(it)
            arenaAsset = null
        }
        p1Asset?.let {
            scene.removeEntities(it.entities)
            assetLoader.destroyAsset(it)
            p1Asset = null
        }
        p2Asset?.let {
            scene.removeEntities(it.entities)
            assetLoader.destroyAsset(it)
            p2Asset = null
        }
    }

    private fun projectWorldToScreenNorm(wx: Float, wy: Float, wz: Float): Pair<Float, Float> {
        val raw = clipVec
        val worldVec = floatArrayOf(wx, wy, wz, 1f)
        Matrix.multiplyMV(raw, 0, vpMat, 0, worldVec, 0)
        val w = raw[3]
        if (w <= 0.05f) return 0.5f to 0.58f
        val ndcX = raw[0] / w
        val ndcY = raw[1] / w
        val sx = (ndcX * 0.5f + 0.5f).coerceIn(0.05f, 0.95f)
        val sy = (0.5f - ndcY * 0.5f).coerceIn(0.12f, 0.92f)
        return sx to sy
    }

    fun tickAndRender(
        frameTimeNanos: Long,
        input: ArenaInputState,
        cameraMode: ArenaCameraMode,
        opponentMode: OpponentMode,
        targetFps: Int,
        onlineSnapshot: AuthoritativeMatchSnapshot?,
        localSlot: Int,
        onOnlineInput: ((Float, Float, Boolean, Boolean, Int, Int, Int, ArenaActionCommand, Int) -> Unit)?,
        onTelemetry: (ArenaTelemetry) -> Unit,
    ) {
        if (destroyed || renderErrorReported || !uiHelper.isReadyToRender || !viewportReady) return
        val vp = view.viewport
        if (vp.width <= 0 || vp.height <= 0) return
        val sc = swapChain ?: return

        val targetFrameNs = 1_000_000_000L / targetFps.coerceIn(30, 90)
        if (lastRenderNanos != 0L && (frameTimeNanos - lastRenderNanos) < (targetFrameNs - 1_500_000L)) {
            return
        }
        val dt = if (lastRenderNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastRenderNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastRenderNanos = frameTimeNanos
        animTimeSec += dt

        val trigJump = input.jumpToken != lastJumpToken
        if (trigJump) lastJumpToken = input.jumpToken

        val trigDodge = input.dodgeToken != lastDodgeToken
        if (trigDodge) lastDodgeToken = input.dodgeToken

        val trigShield = input.shieldToken != lastShieldToken
        if (trigShield) lastShieldToken = input.shieldToken

        var trigAtk = false
        var trigKick = false
        var trigChargedRelease = false
        var trigSpc = false
        var trigUlt = false
        var trigShieldAction = false
        if (input.actionToken != lastActionToken) {
            lastActionToken = input.actionToken
            when (input.actionCommand) {
                ArenaActionCommand.ATTACK -> trigAtk = true
                ArenaActionCommand.KICK -> trigKick = true
                ArenaActionCommand.CHARGED_RELEASE -> trigChargedRelease = true
                ArenaActionCommand.SPECIAL -> trigSpc = true
                ArenaActionCommand.ULTIMATE -> trigUlt = true
                ArenaActionCommand.SHIELD -> trigShieldAction = true
                ArenaActionCommand.NONE -> Unit
            }
        }

        // Project screen-aligned tilt/joystick input into the active 3D camera basis
        val viewFwdX = targetX - camX
        val viewFwdZ = targetZ - camZ
        val viewFwdLen = hypot(viewFwdX, viewFwdZ)
        val (worldMoveX, worldMoveZ) = if (viewFwdLen > 1e-3f) {
            val fx = viewFwdX / viewFwdLen
            val fz = viewFwdZ / viewFwdLen
            val rx = -fz
            val rz = fx
            (rx * input.moveX + fx * (-input.moveZ)).coerceIn(-1f, 1f) to
                (rz * input.moveX + fz * (-input.moveZ)).coerceIn(-1f, 1f)
        } else {
            input.moveX to input.moveZ
        }

        val assetsLoaded = arenaAsset != null && p1Asset != null && p2Asset != null

        if (assetsLoaded) {
            if (onlineSnapshot != null) {
                onlineInputAccum += dt
                val tokenChanged = input.actionToken != lastSentOnlineActionToken ||
                    input.jumpToken != lastSentOnlineJumpToken ||
                    input.dodgeToken != lastSentOnlineDodgeToken ||
                    input.shieldToken != lastSentOnlineShieldToken
                if (tokenChanged || onlineInputAccum >= 0.05f) {
                    onlineInputAccum = 0f
                    lastSentOnlineActionToken = input.actionToken
                    lastSentOnlineJumpToken = input.jumpToken
                    lastSentOnlineDodgeToken = input.dodgeToken
                    lastSentOnlineShieldToken = input.shieldToken
                    onOnlineInput?.invoke(
                        worldMoveX,
                        worldMoveZ,
                        input.isBlocking,
                        input.isChargingAttack,
                        input.jumpToken,
                        input.dodgeToken,
                        input.shieldToken,
                        input.actionCommand,
                        input.actionToken,
                    )
                }
                applyRemoteFighter(sim.p1, onlineSnapshot.p1, dt)
                applyRemoteFighter(sim.p2, onlineSnapshot.p2, dt)
            } else {
                sim.step(
                    dtRaw = dt,
                    p1Cmd = CombatCommand(
                        moveX = worldMoveX,
                        moveZ = worldMoveZ,
                        isBlocking = input.isBlocking,
                        isSprinting = input.isSprinting,
                        isChargingAttack = input.isChargingAttack,
                        triggerJump = trigJump,
                        triggerDodge = trigDodge,
                        triggerShield = trigShield || trigShieldAction,
                        triggerAttack = trigAtk,
                        triggerKick = trigKick,
                        triggerChargedAttack = trigChargedRelease,
                        triggerSpecial = trigSpc,
                        triggerUltimate = trigUlt,
                    ),
                    opponentMode = opponentMode,
                )
            }
        }

        syncFighterVisual(p1Asset, p1Transform, sim.p1, p1Anim, dt)
        syncFighterVisual(p2Asset, p2Transform, sim.p2, p2Anim, dt)
        syncCombatVfx(
            dt = dt,
            latestHitId = onlineSnapshot?.lastHitEvent?.id ?: sim.lastHitEvent?.id ?: 0L,
        )

        // Dynamic 3D Camera framing across Sakura Sky Citadel with orbit & anti-clipping
        val trackedSelf = if (localSlot == 2) sim.p2 else sim.p1
        val dx12 = sim.p2.x - sim.p1.x
        val dz12 = sim.p2.z - sim.p1.z
        val separation = sqrt(dx12 * dx12 + dz12 * dz12)
        val midX = (sim.p1.x + sim.p2.x) * 0.5f
        val midY = max(sim.p1.y, sim.p2.y)
        val midZ = (sim.p1.z + sim.p2.z) * 0.5f

        val orbitYawRad = Math.toRadians(input.cameraOrbitYawDeg.toDouble())
        val orbitPitchRad = Math.toRadians(input.cameraOrbitPitchDeg.coerceIn(-12f, 26f).toDouble())

        val rawCamX: Float
        val rawCamY: Float
        val rawCamZ: Float
        val desiredTgtX: Float
        val desiredTgtY: Float
        val desiredTgtZ: Float

        when {
            onlineSnapshot == null && sim.ultimateCamTimer > 0f -> {
                val fwdX = sin(Math.toRadians(trackedSelf.yawDeg.toDouble())).toFloat()
                val fwdZ = cos(Math.toRadians(trackedSelf.yawDeg.toDouble())).toFloat()
                rawCamX = trackedSelf.x + fwdX * 1.1f - fwdZ * 3.8f
                rawCamY = trackedSelf.y + 1.85f
                rawCamZ = trackedSelf.z + fwdZ * 1.1f + fwdX * 3.8f
                desiredTgtX = trackedSelf.x
                desiredTgtY = trackedSelf.y + 1.25f
                desiredTgtZ = trackedSelf.z
            }
            cameraMode == ArenaCameraMode.CHASE -> {
                val backDist = 6.6f
                val rad = Math.toRadians(trackedSelf.yawDeg.toDouble()) + orbitYawRad
                val elev = (0.36 + orbitPitchRad).coerceIn(0.10, 0.90)
                val horiz = cos(elev).toFloat() * backDist
                desiredTgtX = trackedSelf.x + sin(rad).toFloat() * 1.6f
                desiredTgtY = trackedSelf.y + 1.28f
                desiredTgtZ = trackedSelf.z + cos(rad).toFloat() * 1.6f
                rawCamX = trackedSelf.x - sin(rad).toFloat() * horiz
                rawCamY = desiredTgtY + sin(elev).toFloat() * backDist
                rawCamZ = trackedSelf.z - cos(rad).toFloat() * horiz
            }
            cameraMode == ArenaCameraMode.OVERVIEW -> {
                val baseDist = 26.5f
                val yaw = orbitYawRad + (sin(animTimeSec * 0.14) * 0.14)
                val elev = (0.50 + orbitPitchRad).coerceIn(0.22, 1.05)
                desiredTgtX = midX * 0.28f
                desiredTgtY = 0.8f
                desiredTgtZ = -2.6f
                rawCamX = desiredTgtX + sin(yaw).toFloat() * cos(elev).toFloat() * baseDist
                rawCamY = desiredTgtY + sin(elev).toFloat() * baseDist
                rawCamZ = desiredTgtZ + cos(yaw).toFloat() * cos(elev).toFloat() * baseDist
            }
            else -> {
                desiredTgtX = midX
                desiredTgtY = midY + 1.22f
                desiredTgtZ = midZ - 1.0f
                val baseDist = max(8.8f, separation * 0.92f + 4.4f).coerceAtMost(15.5f)
                val baseHeight = 1.88f + (separation * 0.16f).coerceAtMost(2.8f)
                val totalDist = hypot(baseDist, baseHeight).coerceIn(6.5f, 17.0f)
                val baseElev = atan2(baseHeight.toDouble(), baseDist.toDouble())
                val elev = (baseElev + orbitPitchRad).coerceIn(0.12, 0.96)
                val horiz = cos(elev).toFloat() * totalDist
                rawCamX = desiredTgtX + sin(orbitYawRad).toFloat() * horiz
                rawCamY = desiredTgtY + sin(elev).toFloat() * totalDist
                rawCamZ = desiredTgtZ + cos(orbitYawRad).toFloat() * horiz
            }
        }

        val safeTargetCam = ArenaWorld.resolveCameraPosition(
            targetX = desiredTgtX,
            targetY = desiredTgtY,
            targetZ = desiredTgtZ,
            desiredX = rawCamX,
            desiredY = rawCamY,
            desiredZ = rawCamZ,
        )

        val lerp = (dt * 7.5f).coerceIn(0f, 1f)
        camX += (safeTargetCam.x - camX) * lerp
        camY += (safeTargetCam.y - camY) * lerp
        camZ += (safeTargetCam.z - camZ) * lerp
        val clampedCam = ArenaWorld.clampCameraClearance(camX, camY, camZ)
        camX = clampedCam.x
        camY = clampedCam.y
        camZ = clampedCam.z

        targetX += (desiredTgtX - targetX) * lerp
        targetY += (desiredTgtY - targetY) * lerp
        targetZ += (desiredTgtZ - targetZ) * lerp

        camera.lookAt(
            camX.toDouble(), camY.toDouble(), camZ.toDouble(),
            targetX.toDouble(), targetY.toDouble(), targetZ.toDouble(),
            0.0, 1.0, 0.0,
        )
        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, targetX, targetY, targetZ, 0f, 1f, 0f)
        Matrix.perspectiveM(projMat, 0, viewportVFov, viewportAspect, 0.25f, 160.0f)
        Matrix.multiplyMM(vpMat, 0, projMat, 0, viewMat, 0)

        runCatching {
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view)
                renderer.endFrame()
            }
        }.onFailure { err ->
            Log.e(TAG, "Arena Filament frame render failed", err)
            if (!renderErrorReported) {
                renderErrorReported = true
                onRenderError("3D Arena render error: ${err.message}")
            }
            return
        }

        fpsCount++
        if (fpsWindowStart == 0L) {
            fpsWindowStart = frameTimeNanos
        } else {
            val win = frameTimeNanos - fpsWindowStart
            if (win >= 500_000_000L) {
                lastMeasuredFps = ((fpsCount * 1_000_000_000.0) / win).toInt().coerceAtLeast(1)
                fpsCount = 0
                fpsWindowStart = frameTimeNanos
            }
        }

        hudEmitAccum += dt
        val currentHitId = onlineSnapshot?.lastHitEvent?.id ?: sim.lastHitEvent?.id ?: 0L
        if (hudEmitAccum >= 0.05f || currentHitId != lastEmittedHitId) {
            hudEmitAccum = 0f
            lastEmittedHitId = currentHitId
            val (p1Sx, p1Sy) = projectWorldToScreenNorm(sim.p1.x, sim.p1.y + 1.05f, sim.p1.z)
            val (p2Sx, p2Sy) = projectWorldToScreenNorm(sim.p2.x, sim.p2.y + 1.05f, sim.p2.z)

            val baseHud = if (onlineSnapshot != null) {
                val localRemote = if (localSlot == 2) onlineSnapshot.p2 else onlineSnapshot.p1
                CombatHudSnapshot(
                    p1Hp = onlineSnapshot.p1.hp,
                    p1MaxHp = onlineSnapshot.p1.maxHp,
                    p1Energy = onlineSnapshot.p1.energy,
                    p2Hp = onlineSnapshot.p2.hp,
                    p2MaxHp = onlineSnapshot.p2.maxHp,
                    p2Energy = onlineSnapshot.p2.energy,
                    p1Combo = localRemote.comboCount,
                    p1MaxCombo = localRemote.maxCombo,
                    p1ComboStep = localRemote.comboStep,
                    p1DodgeReady = localRemote.dodgeReady,
                    p1ShieldCooldownSec = localRemote.shieldCooldownSec,
                    p1ShieldActive = onlineSnapshot.p1.shieldActive,
                    p2ShieldActive = onlineSnapshot.p2.shieldActive,
                    p1SpecialCooldownSec = localRemote.specialCooldownSec,
                    p1ChargeProgress = onlineSnapshot.p1.chargeProgress,
                    p2ChargeProgress = onlineSnapshot.p2.chargeProgress,
                    p1AnimState = onlineSnapshot.p1.animState,
                    p2AnimState = onlineSnapshot.p2.animState,
                    p1AttackKind = onlineSnapshot.p1.attackKind,
                    p2AttackKind = onlineSnapshot.p2.attackKind,
                    p1Element = GameCatalog.fighterById(sim.p1.fighterId).element,
                    p2Element = GameCatalog.fighterById(sim.p2.fighterId).element,
                    p1SpecialName = sim.p1.profile.specialName,
                    p1ShieldName = sim.p1.profile.shieldName,
                    p1SpecialCost = sim.p1.profile.specialCost.toInt(),
                    roundTimeSec = onlineSnapshot.roundTimeSec,
                    elapsedTimeSec = onlineSnapshot.elapsedSec,
                    matchPhase = onlineSnapshot.matchPhase,
                    activeActionLabel = localRemote.animState.name.replace('_', ' '),
                    activeZoneLabel = localRemote.zone,
                    fighterSeparation = separation,
                    p1X = sim.p1.x,
                    p1Y = sim.p1.y,
                    p1Z = sim.p1.z,
                    p2X = sim.p2.x,
                    p2Y = sim.p2.y,
                    p2Z = sim.p2.z,
                    lastHitEvent = onlineSnapshot.lastHitEvent,
                )
            } else {
                sim.snapshot()
            }
            onTelemetry(
                ArenaTelemetry(
                    fps = lastMeasuredFps,
                    frameTimeMs = dt * 1000f,
                    hud = baseHud.copy(
                        p1ScreenX = p1Sx,
                        p1ScreenY = p1Sy,
                        p2ScreenX = p2Sx,
                        p2ScreenY = p2Sy,
                    ),
                ),
            )
        }
    }

    private fun applyRemoteFighter(dst: FighterSim, src: RemoteFighterSnapshot, dt: Float) {
        val alpha = (dt * 18f).coerceIn(0f, 1f)
        dst.x += (src.x - dst.x) * alpha
        dst.y += (src.y - dst.y) * alpha
        dst.z += (src.z - dst.z) * alpha
        val deltaYaw = ((src.yawDeg - dst.yawDeg + 540f).mod(360f)) - 180f
        dst.yawDeg += deltaYaw * alpha
        dst.hp = src.hp
        dst.energy = src.energy.toFloat()
        if (dst.state != src.state) {
            dst.stateTimer = 0f
        } else {
            dst.stateTimer += dt
        }
        dst.state = src.state
        dst.animState = src.animState
        dst.attackKind = src.attackKind
        dst.comboStep = src.comboStep
        dst.isKick = src.isKick
        dst.isRunning = src.isRunning
        dst.isSprinting = src.animState == AnimState.SPRINT
        dst.isKnockback = src.isKnockback
        dst.isBlocking = src.animState == AnimState.DEFEND
        dst.shieldTimer = if (src.shieldActive) 1.0f else 0f
        dst.shieldCooldown = src.shieldCooldownSec
        dst.specialCooldown = src.specialCooldownSec
        dst.chargeProgress = src.chargeProgress
        dst.isChargingAttack = src.chargeProgress > 0.05f && src.animState == AnimState.ATTACK && src.attackKind == AttackKind.NONE
        dst.comboCount = src.comboCount
        dst.maxCombo = src.maxCombo
        dst.stateDuration = when (src.attackKind) {
            AttackKind.COMBO_2 -> 0.42f
            AttackKind.COMBO_3 -> 0.50f
            AttackKind.CHARGED -> 0.54f
            AttackKind.AERIAL -> 0.48f
            AttackKind.KICK -> 0.48f
            AttackKind.SPECIAL -> 0.70f
            AttackKind.ULTIMATE -> 1.05f
            else -> when (src.state) {
                FighterCombatState.ATTACK -> 0.40f
                FighterCombatState.SPECIAL -> 0.70f
                FighterCombatState.ULTIMATE -> 1.05f
                FighterCombatState.DODGE -> 0.28f
                FighterCombatState.RECOVERY -> 0.28f
                else -> 0.24f
            }
        }
    }

    private fun syncFighterVisual(
        asset: FilamentAsset?,
        xf: FighterVisualTransform,
        f: FighterSim,
        blend: AnimBlendState,
        dt: Float,
    ) {
        val a = asset ?: return
        val tm = engine.transformManager
        val instance = tm.getInstance(a.root)
        val yawDeg = f.yawDeg
        val animator = a.instance?.animator
        val count = animator?.animationCount ?: 0
        val hasSkinned15 = count >= 15
        val hasSkinned14 = count >= 14
        val koLift = if (!hasSkinned14 && f.state == FighterCombatState.KO) 0.14f else 0f
        val tilt = if (hasSkinned14 && f.state == FighterCombatState.KO) 0f else f.hurtTiltDeg

        // Expressive procedural kinetic combat motion for 0/1-clip imported anime fighters
        var procY = 0f
        var procPitch = 0f
        var procYaw = 0f
        var procRoll = 0f
        if (!hasSkinned14) {
            val dur = f.stateDuration.coerceAtLeast(0.08f)
            val progress = (f.stateTimer / dur).coerceIn(0f, 1f)
            val swing = sin(progress * Math.PI).toFloat()
            when (f.animState) {
                AnimState.IDLE -> {
                    procY = abs(sin(animTimeSec * 2.6f)) * 0.024f
                    procRoll = sin(animTimeSec * 1.4f) * 1.8f
                }
                AnimState.WALK -> {
                    procY = abs(sin(animTimeSec * 8.5f)) * 0.055f
                    procPitch = 7f
                    procRoll = sin(animTimeSec * 8.5f) * 3.5f
                }
                AnimState.RUN, AnimState.SPRINT -> {
                    val mult = if (f.animState == AnimState.SPRINT) 13.5f else 11.0f
                    procY = abs(sin(animTimeSec * mult)) * 0.085f
                    procPitch = if (f.animState == AnimState.SPRINT) 16f else 11f
                    procRoll = sin(animTimeSec * mult) * 4.5f
                }
                AnimState.ATTACK, AnimState.SPECIAL_ATTACK -> {
                    if (f.isChargingAttack) {
                        procY = -0.05f
                        procPitch = -7f
                        procYaw = sin(animTimeSec * 26f) * 3f
                    } else {
                        procY = swing * 0.09f
                        procPitch = swing * if (f.animState == AnimState.SPECIAL_ATTACK) 24f else 18f
                        procYaw = swing * if (f.isKick || f.comboStep == 2) -26f else 24f
                    }
                }
                AnimState.DEFEND -> {
                    procY = -0.06f
                    procPitch = -9f
                }
                AnimState.DODGE -> {
                    procY = swing * 0.12f
                    procRoll = 22f
                }
                AnimState.VICTORY -> {
                    procY = abs(sin(animTimeSec * 3.5f)) * 0.10f
                }
                AnimState.DEFEAT -> {
                    procPitch = -76f
                }
                else -> Unit
            }
        }

        Matrix.setIdentityM(mat4, 0)
        Matrix.translateM(mat4, 0, f.x, f.y + procY + xf.groundOffset + koLift, f.z)
        Matrix.rotateM(mat4, 0, yawDeg + procYaw, 0f, 1f, 0f)
        Matrix.rotateM(mat4, 0, tilt + procPitch, 1f, 0f, 0f)
        if (procRoll != 0f) {
            Matrix.rotateM(mat4, 0, procRoll, 0f, 0f, 1f)
        }
        if (xf.scale != 1f) {
            Matrix.scaleM(mat4, 0, xf.scale, xf.scale, xf.scale)
        }
        if (xf.rawCenterX != 0f || xf.rawCenterZ != 0f) {
            Matrix.translateM(mat4, 0, -xf.rawCenterX, 0f, -xf.rawCenterZ)
        }
        tm.setTransform(instance, mat4)

        if (animator == null || count <= 0) return

        // Map all 15 AnimState modes + combo/charge/aerial sub-motions cleanly to the 15 GLB clips
        val targetClip = when {
            hasSkinned15 -> when (f.animState) {
                AnimState.IDLE -> if (f.turnTimer > 0f) 3 else 0
                AnimState.WALK -> if (f.turnTimer > 0f) 3 else 1
                AnimState.RUN, AnimState.SPRINT -> if (f.turnTimer > 0f) 3 else 2
                AnimState.JUMP, AnimState.FALL -> 8
                AnimState.LAND, AnimState.RECOVERY -> 9
                AnimState.ATTACK -> when {
                    f.isChargingAttack -> 4
                    f.attackKind == AttackKind.COMBO_2 -> 12
                    f.attackKind == AttackKind.COMBO_3 || f.attackKind == AttackKind.KICK || f.attackKind == AttackKind.AERIAL -> 5
                    f.attackKind == AttackKind.CHARGED -> 12
                    else -> if (f.isKick) 5 else 4
                }
                AnimState.SPECIAL_ATTACK -> 12
                AnimState.DEFEND -> 6
                AnimState.DODGE -> 7
                AnimState.HIT_REACTION -> if (f.isKnockback) 11 else 10
                AnimState.VICTORY -> 13
                AnimState.DEFEAT -> 14
            }
            hasSkinned14 -> when (f.animState) {
                AnimState.IDLE, AnimState.LAND, AnimState.RECOVERY -> if (f.turnTimer > 0f) 3 else 0
                AnimState.WALK -> if (f.turnTimer > 0f) 3 else 1
                AnimState.RUN, AnimState.SPRINT -> if (f.turnTimer > 0f) 3 else 2
                AnimState.ATTACK -> if (f.isKick) 5 else 4
                AnimState.DEFEND -> 6
                AnimState.DODGE -> 7
                AnimState.JUMP, AnimState.FALL -> 8
                AnimState.HIT_REACTION -> if (f.isKnockback) 10 else 9
                AnimState.SPECIAL_ATTACK -> 11
                AnimState.VICTORY -> 12
                AnimState.DEFEAT -> 13
            }
            else -> when (f.animState) {
                AnimState.IDLE, AnimState.LAND, AnimState.RECOVERY -> 0
                AnimState.WALK, AnimState.RUN, AnimState.SPRINT -> 1
                AnimState.ATTACK -> 2
                AnimState.DEFEND -> if (count > 3) 3 else 1
                AnimState.DODGE -> if (count > 4) 4 else 1
                AnimState.JUMP, AnimState.FALL -> if (count > 5) 5 else 1
                AnimState.SPECIAL_ATTACK -> if (count > 6) 6 else 2
                AnimState.HIT_REACTION -> if (count > 8) 8 else 1
                AnimState.DEFEAT -> if (count > 9) 9 else 0
                AnimState.VICTORY -> if (count > 10) 10 else 0
            }
        }.coerceIn(0, count - 1)

        if (targetClip != blend.currentClip || f.attackKind != blend.lastAttackKind || f.animState != blend.lastAnimState) {
            blend.prevClip = blend.currentClip
            blend.prevTime = blend.lastPlayTime
            blend.currentClip = targetClip
            blend.blendTimer = 0.15f
            blend.stateElapsed = 0f
        } else {
            blend.stateElapsed += dt
            if (blend.blendTimer > 0f) blend.blendTimer = max(0f, blend.blendTimer - dt)
        }
        blend.lastAnimState = f.animState
        blend.lastAttackKind = f.attackKind

        val duration = animator.getAnimationDuration(targetClip).coerceAtLeast(0.01f)
        val time = when {
            f.animState == AnimState.LAND -> {
                val progress = (1f - (f.landingTimer / 0.24f)).coerceIn(0f, 1f)
                progress * duration
            }
            f.animState == AnimState.RECOVERY -> {
                val progress = (1f - (f.recoveryTimer / 0.28f)).coerceIn(0f, 1f)
                (1f - progress) * (duration * 0.85f)
            }
            f.animState == AnimState.JUMP -> {
                (blend.stateElapsed * 1.4f).coerceAtMost(duration * 0.48f)
            }
            f.animState == AnimState.FALL -> {
                val hoverFrac = 0.56f + (sin(animTimeSec * 7.5f) * 0.10f)
                (hoverFrac * duration).coerceIn(0f, duration)
            }
            f.animState == AnimState.SPRINT -> (animTimeSec * 1.38f) % duration
            (f.animState == AnimState.IDLE || f.animState == AnimState.WALK || f.animState == AnimState.RUN) && f.turnTimer > 0f -> {
                val progress = (1f - (f.turnTimer / 0.24f)).coerceIn(0f, 1f)
                progress * duration
            }
            f.isChargingAttack -> {
                (0.24f + sin(animTimeSec * 18f) * 0.04f) * duration
            }
            f.animState == AnimState.ATTACK && f.attackKind == AttackKind.COMBO_2 -> {
                val progress = (f.stateTimer / f.stateDuration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                (progress * 0.55f) * duration
            }
            f.animState == AnimState.ATTACK ||
                f.animState == AnimState.SPECIAL_ATTACK ||
                f.animState == AnimState.DODGE -> {
                val progress = (f.stateTimer / f.stateDuration.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                progress * duration
            }
            f.animState == AnimState.DEFEAT -> blend.stateElapsed.coerceAtMost(duration)
            f.animState == AnimState.HIT_REACTION -> blend.stateElapsed.coerceAtMost(duration * 0.85f)
            else -> animTimeSec % duration
        }
        blend.lastPlayTime = time

        animator.applyAnimation(targetClip, time)
        if (blend.blendTimer > 0f && blend.prevClip != targetClip && blend.prevClip in 0 until count) {
            val prevDur = animator.getAnimationDuration(blend.prevClip).coerceAtLeast(0.01f)
            val prevAlpha = (blend.blendTimer / 0.15f).coerceIn(0f, 1f)
            animator.applyCrossFade(blend.prevClip, blend.prevTime % prevDur, prevAlpha)
        }
        animator.updateBoneMatrices()
    }

    private fun syncCombatVfx(dt: Float, latestHitId: Long) {
        if (latestHitId != 0L && latestHitId != lastProcessedVfxHitId) {
            lastProcessedVfxHitId = latestHitId
            impactRingTimer = 0.34f
            impactRingX = (sim.p1.x + sim.p2.x) * 0.5f
            impactRingY = (sim.p1.y + sim.p2.y) * 0.5f + 0.08f
            impactRingZ = (sim.p1.z + sim.p2.z) * 0.5f
        }
        updateVfxSlot(p1Vfx, sim.p1, dt)
        updateVfxSlot(p2Vfx, sim.p2, dt)

        val showImpactRing = impactRingTimer > 0f && impactRingAsset != null
        impactRingVisible = setVfxVisible(impactRingAsset, impactRingVisible, showImpactRing)
        if (showImpactRing) {
            impactRingTimer = max(0f, impactRingTimer - dt)
            val progress = 1f - (impactRingTimer / 0.34f)
            val s = 0.55f + progress * 2.25f
            impactRingAsset?.let { ring ->
                Matrix.setIdentityM(mat4, 0)
                Matrix.translateM(mat4, 0, impactRingX, impactRingY, impactRingZ)
                Matrix.rotateM(mat4, 0, animTimeSec * 140f, 0f, 1f, 0f)
                Matrix.scaleM(mat4, 0, s, 1.0f, s)
                val tm = engine.transformManager
                tm.setTransform(tm.getInstance(ring.root), mat4)
            }
        }
    }

    private fun updateVfxSlot(slot: VfxSlot, f: FighterSim, dt: Float) {
        val tm = engine.transformManager

        // 1. 3D Crescent Slash Arc during active punches, kicks, combos, specials
        val activeSlash = (f.animState == AnimState.ATTACK || f.animState == AnimState.SPECIAL_ATTACK) && !f.isChargingAttack
        slot.slashVisible = setVfxVisible(slot.slashAsset, slot.slashVisible, activeSlash)
        if (activeSlash) {
            slot.slashAsset?.let { slash ->
                val progress = (f.stateTimer / f.stateDuration.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                val arcScale = if (f.animState == AnimState.SPECIAL_ATTACK) 1.55f else 1.15f
                val rollDeg = when {
                    f.isKick || f.attackKind == AttackKind.KICK -> -24f
                    f.comboStep == 2 -> 28f
                    f.comboStep == 3 || f.attackKind == AttackKind.CHARGED -> 0f
                    else -> -14f
                }
                val yawSweep = (progress - 0.5f) * 85f
                val fwdX = sin(Math.toRadians(f.yawDeg.toDouble())).toFloat()
                val fwdZ = cos(Math.toRadians(f.yawDeg.toDouble())).toFloat()
                Matrix.setIdentityM(mat4, 0)
                Matrix.translateM(mat4, 0, f.x + fwdX * 0.42f, f.y + 1.05f, f.z + fwdZ * 0.42f)
                Matrix.rotateM(mat4, 0, f.yawDeg + yawSweep, 0f, 1f, 0f)
                Matrix.rotateM(mat4, 0, rollDeg, 0f, 0f, 1f)
                Matrix.scaleM(mat4, 0, arcScale, arcScale, arcScale)
                tm.setTransform(tm.getInstance(slash.root), mat4)
            }
        }

        // 2. 3D Shield Dome when defending or Barrier ability is active
        val showShield = f.shieldTimer > 0f || f.animState == AnimState.DEFEND
        slot.shieldVisible = setVfxVisible(slot.shieldAsset, slot.shieldVisible, showShield)
        if (showShield) {
            slot.shieldAsset?.let { shield ->
                val sc = if (f.shieldTimer > 0f) 0.88f + sin(animTimeSec * 8f) * 0.04f else 0.72f
                Matrix.setIdentityM(mat4, 0)
                Matrix.translateM(mat4, 0, f.x, f.y + 0.12f, f.z)
                Matrix.rotateM(mat4, 0, animTimeSec * 52f, 0f, 1f, 0f)
                Matrix.scaleM(mat4, 0, sc, sc, sc)
                tm.setTransform(tm.getInstance(shield.root), mat4)
            }
        }

        // 3. 3D Swirling Aura Vortex during Charge, Sprint, or Special
        val showAura = f.isChargingAttack || f.animState == AnimState.SPRINT || f.animState == AnimState.SPECIAL_ATTACK
        slot.auraVisible = setVfxVisible(slot.auraAsset, slot.auraVisible, showAura)
        if (showAura) {
            slot.auraAsset?.let { aura ->
                val baseScale = if (f.isChargingAttack) 0.82f + f.chargeProgress * 0.55f else 0.92f
                Matrix.setIdentityM(mat4, 0)
                Matrix.translateM(mat4, 0, f.x, f.y + 0.02f, f.z)
                Matrix.rotateM(mat4, 0, animTimeSec * 220f, 0f, 1f, 0f)
                Matrix.scaleM(mat4, 0, baseScale, 0.85f + sin(animTimeSec * 12f) * 0.08f, baseScale)
                tm.setTransform(tm.getInstance(aura.root), mat4)
            }
        }

        // 4. Ground dust shockwave ring on landing
        if (f.animState == AnimState.LAND && slot.ringTimer <= 0f) {
            slot.ringTimer = 0.24f
            slot.ringX = f.x
            slot.ringY = f.y + 0.03f
            slot.ringZ = f.z
        }
        val showLandRing = slot.ringTimer > 0f && slot.ringAsset != null
        slot.ringVisible = setVfxVisible(slot.ringAsset, slot.ringVisible, showLandRing)
        if (showLandRing) {
            slot.ringTimer = max(0f, slot.ringTimer - dt)
            val progress = 1f - (slot.ringTimer / 0.24f)
            val s = 0.45f + progress * 1.15f
            slot.ringAsset?.let { ring ->
                Matrix.setIdentityM(mat4, 0)
                Matrix.translateM(mat4, 0, slot.ringX, slot.ringY, slot.ringZ)
                Matrix.scaleM(mat4, 0, s, 1.0f, s)
                tm.setTransform(tm.getInstance(ring.root), mat4)
            }
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        runCatching {
            uiHelper.detach()
            displayHelper.detach()
            engine.flushAndWait()
            clearAssets()
            if (lightEntities.isNotEmpty()) {
                scene.removeEntities(lightEntities)
                lightEntities.forEach {
                    engine.destroyEntity(it)
                    EntityManager.get().destroy(it)
                }
                lightEntities = intArrayOf()
            }
            colorGrading?.let {
                view.colorGrading = null
                engine.destroyColorGrading(it)
                colorGrading = null
            }
            envBundle?.let {
                scene.skybox = null
                scene.indirectLight = null
                it.destroy(engine)
                envBundle = null
            }
            swapChain?.let {
                engine.destroySwapChain(it)
                swapChain = null
            }
            resourceLoader.destroy()
            assetLoader.destroy()
            materialProvider.destroyMaterials()
            materialProvider.destroy()
            engine.destroyRenderer(renderer)
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            engine.destroy()
            Log.i(TAG, "ArenaFilamentHolder destroyed cleanly")
        }.onFailure { err ->
            Log.w(TAG, "Error during ArenaFilamentHolder destroy", err)
        }
    }
}
