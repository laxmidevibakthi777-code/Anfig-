package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.Uri
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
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
import com.example.data.GameSettings
import com.example.data.GraphicsPreset
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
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
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class LoadedModelTelemetry(
    val sourceLabel: String,
    val sizeBytes: Long,
    val animationNames: List<String>,
    val activeAnimationDurationSec: Float,
    val renderableCount: Int,
    val isCustomImport: Boolean,
)

data class RenderPerfStats(
    val fps: Int = 0,
    val frameTimeMs: Float = 0f,
)

sealed interface ModelSource {
    data class Asset(val assetPath: String, val label: String) : ModelSource
    data class ContentUri(val uri: Uri, val label: String) : ModelSource
}

object FilamentRuntime {
    private const val TAG = "FilamentRuntime"
    private const val GLB_MAGIC = 0x46546C67 // "glTF" little-endian
    private const val GLB_MIN_HEADER_BYTES = 20

    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    Filament.init()
                    Gltfio.init()
                    Utils.init()
                    initialized = true
                    Log.i(TAG, "Filament, Gltfio, and Utils native libraries initialized")
                }
            }
        }
    }

    fun createEngineSafely(): Engine {
        ensureInitialized()
        return runCatching {
            Engine.create(Engine.Backend.OPENGL).also {
                Log.i(TAG, "Created Filament engine with backend=${it.backend}")
            }
        }.onFailure { openGlErr ->
            Log.w(TAG, "Explicit OPENGL backend create failed; retrying default Engine.create()", openGlErr)
        }.getOrElse {
            Engine.create().also {
                Log.i(TAG, "Created Filament engine with fallback backend=${it.backend}")
            }
        }
    }

    fun validateGlbBytes(bytes: ByteArray, label: String): Result<Unit> = runCatching {
        require(bytes.size >= GLB_MIN_HEADER_BYTES) {
            "GLB '$label' is truncated (${bytes.size} bytes; minimum $GLB_MIN_HEADER_BYTES)."
        }
        val header = ByteBuffer.wrap(bytes, 0, GLB_MIN_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        val magic = header.int
        require(magic == GLB_MAGIC) {
            "GLB '$label' has invalid magic header (0x${magic.toString(16)})."
        }
        val version = header.int
        require(version == 2) {
            "GLB '$label' uses unsupported glTF version $version (expected 2)."
        }
        val declaredLength = header.int
        require(declaredLength in GLB_MIN_HEADER_BYTES..bytes.size) {
            "GLB '$label' length mismatch (declared $declaredLength, actual ${bytes.size})."
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun FilamentViewport(
    modelSource: ModelSource,
    settings: GameSettings,
    selectedAnimationIndex: Int,
    isPlaying: Boolean,
    playbackSpeed: Float,
    cameraResetToken: Int,
    onModelLoaded: (LoadedModelTelemetry) -> Unit,
    onError: (String) -> Unit,
    onPerfStats: (RenderPerfStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val choreographer = remember { Choreographer.getInstance() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestOnError by rememberUpdatedState(onError)

    val currentPlaying by rememberUpdatedState(isPlaying)
    val currentSpeed by rememberUpdatedState(playbackSpeed)
    val currentAnimIdx by rememberUpdatedState(selectedAnimationIndex)
    val currentTargetFps by rememberUpdatedState(if (settings.batterySaver) minOf(settings.targetFps, 30) else settings.targetFps)
    val currentOnPerfStats by rememberUpdatedState(onPerfStats)

    var holderRef by remember { mutableStateOf<StudioFilamentHolder?>(null) }
    var isDisposed by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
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

    // Load GLB bytes (+ optional studio pedestal) off the main thread whenever modelSource changes
    var loadedPayload by remember { mutableStateOf<Triple<ModelSource, ByteArray, ByteArray?>?>(null) }
    LaunchedEffect(modelSource) {
        val result = withContext(Dispatchers.IO) {
            readModelBytes(context, modelSource).map { modelBytes ->
                val pedestalBytes = runCatching {
                    context.assets.open("props/studio_pedestal.glb").use { it.readBytes() }
                }.getOrNull()
                Triple(modelSource, modelBytes, pedestalBytes)
            }
        }
        result.onSuccess { payload ->
            loadedPayload = payload
        }.onFailure { err ->
            onError(err.message ?: "Failed to read GLB model file.")
        }
    }

    // Apply GLB buffer into Filament StudioFilamentHolder once both holder & bytes are ready
    LaunchedEffect(holderRef, loadedPayload) {
        val holder = holderRef ?: return@LaunchedEffect
        val (source, bytes, pedestalBytes) = loadedPayload ?: return@LaunchedEffect
        val label = when (source) {
            is ModelSource.Asset -> source.label
            is ModelSource.ContentUri -> source.label
        }
        runCatching {
            val telemetry = holder.loadModel(
                bytes = bytes,
                label = label,
                isCustomImport = source is ModelSource.ContentUri,
                pedestalBytes = pedestalBytes,
            )
            loadedPayload = null
            onModelLoaded(telemetry)
        }.onFailure { err ->
            loadedPayload = null
            Log.e("FilamentViewport", "Failed to load model '$label'", err)
            onError(err.message ?: "Invalid GLB format or unsupported glTF extension.")
        }
    }

    // Re-apply graphics preset options whenever Settings change
    LaunchedEffect(holderRef, settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver) {
        holderRef?.applyPreset(settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver)
    }

    // Reset animation clock when clip changes
    LaunchedEffect(holderRef, selectedAnimationIndex) {
        holderRef?.resetAnimationClock()
    }

    // Re-center full-body studio camera when user taps reset
    LaunchedEffect(holderRef, cameraResetToken) {
        if (cameraResetToken > 0) {
            holderRef?.resetCamera()
        }
    }

    // Choreographer render loop
    val frameCallback = remember {
        object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (isDisposed || isPaused || errorReported) return
                holderRef?.tickAndRender(
                    frameTimeNanos = frameTimeNanos,
                    animIdx = currentAnimIdx,
                    isPlaying = currentPlaying,
                    playbackSpeed = currentSpeed,
                    targetFps = currentTargetFps,
                    onPerfStats = currentOnPerfStats,
                )
                if (!isDisposed && !isPaused && !errorReported) {
                    choreographer.postFrameCallback(this)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        isDisposed = false
        val initOk = runCatching {
            FilamentRuntime.ensureInitialized()
        }.onFailure { err ->
            onError("Failed to initialize Google Filament native runtime: ${err.message}")
        }.isSuccess

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isPaused = false
                    if (initOk && !isDisposed) {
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

        if (initOk && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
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

    // Use TextureView instead of SurfaceView so Compose NavHost fade transitions & Roster/Studio
    // navigation never suffer black hole-punching or Z-order surface corruption.
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                val holder = runCatching {
                    FilamentRuntime.ensureInitialized()
                    StudioFilamentHolder(ctx, this, onRenderError = reportError).also { h ->
                        h.applyPreset(settings.graphicsPreset, settings.dynamicResolution, settings.batterySaver)
                    }
                }.onFailure { err ->
                    Log.e("FilamentViewport", "Unable to start Filament TextureView", err)
                    post { reportError("Unable to start Filament 3D Studio (GLES 3.0 required): ${err.message}") }
                }.getOrNull()
                holderRef = holder

                var lastX = 0f
                var lastY = 0f
                var activePointerId = MotionEvent.INVALID_POINTER_ID
                val scaleDetector = ScaleGestureDetector(
                    ctx,
                    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(detector: ScaleGestureDetector): Boolean {
                            holder?.onPinchZoom(detector.scaleFactor)
                            return true
                        }
                    },
                )

                setOnTouchListener { _, event ->
                    val h = holder ?: return@setOnTouchListener false
                    scaleDetector.onTouchEvent(event)
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            activePointerId = event.getPointerId(0)
                            lastX = event.x
                            lastY = event.y
                            h.setDragging(true)
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            h.setDragging(true)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (!scaleDetector.isInProgress && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                                val idx = event.findPointerIndex(activePointerId)
                                if (idx >= 0) {
                                    val dx = event.getX(idx) - lastX
                                    val dy = event.getY(idx) - lastY
                                    lastX = event.getX(idx)
                                    lastY = event.getY(idx)
                                    h.onDragOrbit(dx, dy)
                                }
                            }
                        }
                        MotionEvent.ACTION_POINTER_UP -> {
                            val liftedIdx = event.actionIndex
                            val liftedId = event.getPointerId(liftedIdx)
                            if (liftedId == activePointerId) {
                                val newIdx = if (liftedIdx == 0) 1 else 0
                                if (newIdx < event.pointerCount) {
                                    activePointerId = event.getPointerId(newIdx)
                                    lastX = event.getX(newIdx)
                                    lastY = event.getY(newIdx)
                                } else {
                                    activePointerId = MotionEvent.INVALID_POINTER_ID
                                }
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            activePointerId = MotionEvent.INVALID_POINTER_ID
                            h.setDragging(false)
                        }
                    }
                    true
                }
            }
        },
    )
}

private const val STUDIO_TAG = "StudioFilamentHolder"

private class StudioFilamentHolder(
    private val context: Context,
    private val textureView: TextureView,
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

    private var swapChain: SwapChain? = null
    private var envBundle: HdrEnvironmentBuilder.EnvironmentBundle? = null
    private var colorGrading: ColorGrading? = null
    private var lightEntities: IntArray = intArrayOf()

    private var characterAsset: FilamentAsset? = null
    private var pedestalAsset: FilamentAsset? = null

    private var destroyed = false
    private var viewportReady = false
    private var renderErrorReported = false

    // Spherical orbit camera centered on full-body fighter silhouette
    private var desiredYawDeg = 22f
    private var desiredPitchDeg = 8f
    private var desiredDistance = 3.30f
    private var currentYawDeg = 22f
    private var currentPitchDeg = 8f
    private var currentDistance = 3.30f
    private var targetCenterY = 0.94f
    private var isDragging = false
    private var autoSpinCooldownSec = 0f

    // Animation & performance timing
    private var activeAnimStartNanos = System.nanoTime()
    private var pausedElapsedSec = 0f
    private var lastFrameNanos = 0L
    private var fpsAccumFrames = 0
    private var fpsWindowStartNanos = 0L

    private val modelMatrix = FloatArray(16)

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
            camera.setProjection(36.0, 16.0 / 9.0, 0.1, 60.0, Camera.Fov.VERTICAL)
            updateCameraTransform(1.0f)

            step = "setupStudioLighting"
            setupStudioLighting()

            step = "uiHelper.attachTo"
            uiHelper.isOpaque = true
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
                            textureView.display ?: displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
                        if (display != null) {
                            displayHelper.attach(renderer, display)
                        }
                    }.onFailure { err ->
                        Log.e(STUDIO_TAG, "Failed to attach SwapChain to TextureView Surface", err)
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
                            Log.w(STUDIO_TAG, "Error destroying SwapChain on detach", err)
                        }
                    }
                }

                override fun onResized(width: Int, height: Int) {
                    if (destroyed || width <= 0 || height <= 0) return
                    view.viewport = Viewport(0, 0, width, height)
                    viewportReady = true
                    val aspect = width.toDouble() / height.toDouble()
                    val vFov = if (aspect >= 1.0) 36.0 else 44.0
                    camera.setProjection(vFov, aspect, 0.1, 60.0, Camera.Fov.VERTICAL)
                }
            }
            uiHelper.attachTo(textureView)
        } catch (err: Throwable) {
            Log.e(STUDIO_TAG, "StudioFilamentHolder init failed at '$step'", err)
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
            throw IllegalStateException("Studio init failed at $step: ${err.message}", err)
        }
    }

    private fun setupStudioLighting() {
        colorGrading = runCatching {
            ColorGrading.Builder()
                .toneMapping(ColorGrading.ToneMapping.ACES)
                .contrast(1.08f)
                .vibrance(1.14f)
                .saturation(1.08f)
                .build(engine)
                .also { view.colorGrading = it }
        }.onFailure { err ->
            Log.w(STUDIO_TAG, "ACES ColorGrading unavailable; using default", err)
        }.getOrNull()

        val bundle = HdrEnvironmentBuilder.createStudioEnvironment(engine)
        envBundle = bundle
        scene.skybox = bundle.skybox
        scene.indirectLight = bundle.indirectLight

        // Warm sculpted key light with high-res shadow map
        val keyLight = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.96f, 0.92f)
            .intensity(98_000f)
            .direction(-0.42f, -0.74f, -0.52f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 1024
                    shadowCascades = 1
                    stable = true
                    constantBias = 0.008f
                    normalBias = 0.018f
                    screenSpaceContactShadows = false
                },
            )
            .build(engine, keyLight)

        // Crisp cyber-cyan silhouette rim light from behind-left
        val rimCyan = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.20f, 0.88f, 1.0f)
            .intensity(56_000f)
            .direction(0.66f, -0.24f, 0.71f)
            .castShadows(false)
            .build(engine, rimCyan)

        // Warm solar-crimson bounce fill from lower-right
        val rimCrimson = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.28f, 0.36f)
            .intensity(28_000f)
            .direction(-0.74f, 0.22f, 0.64f)
            .castShadows(false)
            .build(engine, rimCrimson)

        lightEntities = intArrayOf(keyLight, rimCyan, rimCrimson)
        lightEntities.forEach { scene.addEntity(it) }
    }

    fun applyPreset(
        preset: GraphicsPreset,
        dynamicResolution: Boolean,
        batterySaver: Boolean,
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
                runCatching { view.sampleCount = 1 }
                runCatching {
                    view.bloomOptions = view.bloomOptions.apply {
                        enabled = true
                        threshold = true
                        highlight = 0.92f
                        strength = 0.16f
                    }
                }
                runCatching { view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false; ssctEnabled = false; bentNormals = false } }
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
                runCatching { view.sampleCount = 1 }
                runCatching {
                    view.bloomOptions = view.bloomOptions.apply {
                        enabled = true
                        threshold = true
                        highlight = 0.88f
                        strength = 0.22f
                    }
                }
                runCatching {
                    view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply {
                        enabled = true
                        quality = View.QualityLevel.LOW
                        bentNormals = false
                        radius = 0.24f
                        intensity = 0.80f
                        ssctEnabled = false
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

    fun loadModel(
        bytes: ByteArray,
        label: String,
        isCustomImport: Boolean,
        pedestalBytes: ByteArray?,
    ): LoadedModelTelemetry {
        if (destroyed) throw IllegalStateException("Viewport already destroyed")
        FilamentRuntime.validateGlbBytes(bytes, label).getOrThrow()

        // Load studio pedestal once if available
        if (pedestalAsset == null && pedestalBytes != null) {
            runCatching {
                FilamentRuntime.validateGlbBytes(pedestalBytes, "props/studio_pedestal.glb").getOrThrow()
                val pBuf = ByteBuffer.allocateDirect(pedestalBytes.size).apply {
                    order(ByteOrder.nativeOrder())
                    put(pedestalBytes)
                    rewind()
                }
                val pAsset = assetLoader.createAsset(pBuf)
                if (pAsset != null) {
                    resourceLoader.loadResources(pAsset)
                    pAsset.releaseSourceData()
                    scene.addEntities(pAsset.entities)
                    enableShadows(pAsset, castShadows = false, receiveShadows = true)
                    pedestalAsset = pAsset
                }
            }.onFailure { err ->
                Log.w(STUDIO_TAG, "Optional studio pedestal load skipped", err)
            }
        }

        // Destroy previous fighter asset cleanly
        characterAsset?.let { prev ->
            scene.removeEntities(prev.entities)
            assetLoader.destroyAsset(prev)
            characterAsset = null
        }

        val directBuffer = ByteBuffer.allocateDirect(bytes.size).apply {
            order(ByteOrder.nativeOrder())
            put(bytes)
            rewind()
        }
        val asset = assetLoader.createAsset(directBuffer)
            ?: throw IllegalStateException("Filament failed to parse GLB '$label'.")
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()
        resourceLoader.evictResourceData()

        // Normalize bounding box: scale hero height to ~1.88m, center XZ=0, rest soles flush at y=0
        val box = asset.boundingBox
        val cx = box.center[0]
        val cy = box.center[1]
        val cz = box.center[2]
        val hx = box.halfExtent[0].coerceAtLeast(0.05f)
        val hy = box.halfExtent[1].coerceAtLeast(0.10f)
        val hz = box.halfExtent[2].coerceAtLeast(0.05f)
        val height = hy * 2f
        val horizMax = max(hx, hz) * 2f
        val normScale = if (horizMax > height * 1.45f) {
            1.95f / horizMax
        } else {
            1.88f / height
        }
        val minY = cy - hy

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.scaleM(modelMatrix, 0, normScale, normScale, normScale)
        Matrix.translateM(modelMatrix, 0, -cx, -minY, -cz)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(asset.root), modelMatrix)

        scene.addEntities(asset.entities)
        enableShadows(asset, castShadows = true, receiveShadows = true)
        characterAsset = asset

        val normalizedHeight = height * normScale
        targetCenterY = (normalizedHeight * 0.50f).coerceIn(0.65f, 1.15f)
        resetCamera()
        resetAnimationClock()

        val animator = asset.instance?.animator
        val animNames = if (animator != null && animator.animationCount > 0) {
            List(animator.animationCount) { idx ->
                animator.getAnimationName(idx).ifBlank { "clip_$idx" }
            }
        } else {
            emptyList()
        }
        val firstDuration = if (animator != null && animator.animationCount > 0) {
            animator.getAnimationDuration(0)
        } else {
            0f
        }
        return LoadedModelTelemetry(
            sourceLabel = label,
            sizeBytes = bytes.size.toLong(),
            animationNames = animNames,
            activeAnimationDurationSec = firstDuration,
            renderableCount = asset.entities.size,
            isCustomImport = isCustomImport,
        )
    }

    private fun enableShadows(asset: FilamentAsset, castShadows: Boolean, receiveShadows: Boolean) {
        val rm = engine.renderableManager
        for (entity in asset.entities) {
            if (rm.hasComponent(entity)) {
                val inst = rm.getInstance(entity)
                rm.setCastShadows(inst, castShadows)
                rm.setReceiveShadows(inst, receiveShadows)
                rm.setScreenSpaceContactShadows(inst, false)
            }
        }
    }

    fun setDragging(dragging: Boolean) {
        isDragging = dragging
        if (!dragging) {
            autoSpinCooldownSec = 1.6f
        }
    }

    fun onDragOrbit(dxPx: Float, dyPx: Float) {
        desiredYawDeg = (desiredYawDeg - dxPx * 0.34f).mod(360f)
        desiredPitchDeg = (desiredPitchDeg + dyPx * 0.22f).coerceIn(-18f, 48f)
        autoSpinCooldownSec = 1.8f
    }

    fun onPinchZoom(scaleFactor: Float) {
        if (scaleFactor > 0.1f) {
            desiredDistance = (desiredDistance / scaleFactor).coerceIn(1.45f, 5.8f)
            autoSpinCooldownSec = 1.2f
        }
    }

    fun resetCamera() {
        desiredYawDeg = 22f
        desiredPitchDeg = 8f
        desiredDistance = 3.30f
        autoSpinCooldownSec = 1.2f
    }

    fun resetAnimationClock() {
        activeAnimStartNanos = System.nanoTime()
        pausedElapsedSec = 0f
    }

    private fun updateCameraTransform(dt: Float) {
        if (!isDragging) {
            if (autoSpinCooldownSec > 0f) {
                autoSpinCooldownSec = max(0f, autoSpinCooldownSec - dt)
            } else {
                desiredYawDeg = (desiredYawDeg + dt * 11.5f).mod(360f)
            }
        }
        val lerp = (dt * 12f).coerceIn(0f, 1f)
        val deltaYaw = ((desiredYawDeg - currentYawDeg + 540f).mod(360f)) - 180f
        currentYawDeg = (currentYawDeg + deltaYaw * lerp).mod(360f)
        currentPitchDeg += (desiredPitchDeg - currentPitchDeg) * lerp
        currentDistance += (desiredDistance - currentDistance) * lerp

        val yawRad = Math.toRadians(currentYawDeg.toDouble())
        val pitchRad = Math.toRadians(currentPitchDeg.toDouble())
        val horiz = cos(pitchRad) * currentDistance
        val camX = sin(yawRad) * horiz
        val camY = targetCenterY + sin(pitchRad) * currentDistance
        val camZ = cos(yawRad) * horiz

        camera.lookAt(
            camX, camY.coerceAtLeast(0.18), camZ,
            0.0, targetCenterY.toDouble(), 0.0,
            0.0, 1.0, 0.0,
        )
    }

    fun tickAndRender(
        frameTimeNanos: Long,
        animIdx: Int,
        isPlaying: Boolean,
        playbackSpeed: Float,
        targetFps: Int,
        onPerfStats: (RenderPerfStats) -> Unit,
    ) {
        if (destroyed || renderErrorReported || !uiHelper.isReadyToRender || !viewportReady) return
        val vp = view.viewport
        if (vp.width <= 0 || vp.height <= 0) return
        val sc = swapChain ?: return

        val targetFrameNs = 1_000_000_000L / targetFps.coerceIn(30, 90)
        if (lastFrameNanos != 0L && (frameTimeNanos - lastFrameNanos) < (targetFrameNs - 1_500_000L)) {
            return
        }
        val dtNs = if (lastFrameNanos == 0L) 16_666_667L else (frameTimeNanos - lastFrameNanos)
        lastFrameNanos = frameTimeNanos
        val dt = (dtNs / 1_000_000_000f).coerceIn(0.001f, 0.05f)

        characterAsset?.instance?.animator?.let { animator ->
            val count = animator.animationCount
            if (count > 0) {
                val safeIdx = animIdx.coerceIn(0, count - 1)
                val duration = animator.getAnimationDuration(safeIdx).coerceAtLeast(0.01f)
                val elapsedSec = if (isPlaying) {
                    val raw = ((frameTimeNanos - activeAnimStartNanos) / 1_000_000_000f) * playbackSpeed
                    pausedElapsedSec = raw
                    raw % duration
                } else {
                    activeAnimStartNanos = frameTimeNanos - ((pausedElapsedSec / playbackSpeed.coerceAtLeast(0.1f)) * 1_000_000_000f).toLong()
                    pausedElapsedSec % duration
                }
                animator.applyAnimation(safeIdx, elapsedSec)
                animator.updateBoneMatrices()
            }
        }

        updateCameraTransform(dt)

        runCatching {
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view)
                renderer.endFrame()
            }
        }.onFailure { err ->
            Log.e(STUDIO_TAG, "Studio Filament frame render failed", err)
            if (!renderErrorReported) {
                renderErrorReported = true
                onRenderError("3D Studio render error: ${err.message}")
            }
            return
        }

        fpsAccumFrames++
        if (fpsWindowStartNanos == 0L) {
            fpsWindowStartNanos = frameTimeNanos
        } else {
            val windowNs = frameTimeNanos - fpsWindowStartNanos
            if (windowNs >= 500_000_000L) {
                val measuredFps = ((fpsAccumFrames * 1_000_000_000.0) / windowNs).toInt().coerceAtLeast(1)
                val frameMs = (dtNs / 1_000_000.0).toFloat()
                onPerfStats(RenderPerfStats(fps = measuredFps, frameTimeMs = frameMs))
                fpsAccumFrames = 0
                fpsWindowStartNanos = frameTimeNanos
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
            characterAsset?.let {
                scene.removeEntities(it.entities)
                assetLoader.destroyAsset(it)
                characterAsset = null
            }
            pedestalAsset?.let {
                scene.removeEntities(it.entities)
                assetLoader.destroyAsset(it)
                pedestalAsset = null
            }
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
        }.onFailure { err ->
            Log.w(STUDIO_TAG, "Error during StudioFilamentHolder destroy", err)
        }
    }
}

private fun readModelBytes(context: Context, source: ModelSource): Result<ByteArray> = runCatching {
    when (source) {
        is ModelSource.Asset -> {
            context.assets.open(source.assetPath).use { it.readBytes() }
        }
        is ModelSource.ContentUri -> {
            context.contentResolver.openInputStream(source.uri)?.use { it.readBytes() }
                ?: error("Could not open selected GLB file.")
        }
    }
}
