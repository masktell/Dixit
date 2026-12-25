package app.dixit.penguin

import android.content.res.AssetManager
import android.view.Surface
import app.dixit.core.penguin.PenguinRig
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Le modèle, la lumière et la caméra. */
internal class PenguinStage(assets: AssetManager) {
    private val engine = Engine.create()
    private val renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera = engine.createCamera(cameraEntity)
    private val light = EntityManager.get().create()
    private val colors = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
    private val surroundings = surroundings()
    private val indirect = IndirectLight.Builder().reflections(surroundings)
        .irradiance(2, floatArrayOf(0.56f, 0.56f, 0.58f, 0.20f, 0.20f, 0.20f, 0.13f, 0.13f, 0.13f, -0.05f, -0.05f, -0.05f))
        .intensity(1f).build(engine)
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val model = checkNotNull(loader.createAsset(assets.open("penguin.glb").use { it.readBytes() }.direct()))
    private val rig = PenguinRig()
    /** Entités, et non instances : Filament renumérote les instances à chaque mise à jour des positions. */
    private val parts: List<Pair<Int, FloatArray>>
    private var target: SwapChain? = null

    init {
        ResourceLoader(engine).apply { loadResources(model); destroy() }
        model.releaseSourceData()
        parts = rig.parts.map { (name, matrix) -> model.getFirstEntityByName(name) to matrix }
        // Les pièces bougent plus que leur boîte d'origine.
        for (entity in model.renderableEntities) engine.renderableManager.run { setCulling(getInstance(entity), false) }
        scene.addEntities(model.entities)

        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 0.98f, 0.95f).intensity(1.5f)
            .direction(0.55f, -0.75f, -0.75f).build(engine, light)
        scene.addEntity(light)
        scene.indirectLight = indirect

        camera.setExposure(1f)
        camera.lookAt(1.35, 1.95, 8.9, 0.0, 1.30, 0.0, 0.0, 1.0, 0.0)
        view.scene = scene
        view.camera = camera
        view.colorGrading = colors
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
        renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; setClearColor(0.0, 0.0, 0.0, 0.0) }
    }

    fun attach(surface: Surface, flags: Long) {
        target?.let(engine::destroySwapChain)
        target = engine.createSwapChain(surface, flags)
    }

    fun detach() {
        target?.let(engine::destroySwapChain)
        target = null
        engine.flushAndWait()
    }

    /** Dessine le manchot entre les lignes [top] et [bottom] d'une surface de [width] sur [height] pixels. */
    fun draw(pose: FloatArray, width: Int, height: Int, top: Int, bottom: Int, time: Long) {
        val target = target ?: return
        if (bottom - top < 16 || width == 0) return
        rig.apply(pose)
        val transforms = engine.transformManager
        transforms.openLocalTransformTransaction()
        for ((entity, matrix) in parts) transforms.setTransform(transforms.getInstance(entity), matrix)
        transforms.commitLocalTransformTransaction()
        model.instance.animator.updateBoneMatrices()

        val aspect = width.toDouble() / (bottom - top)
        view.viewport = Viewport(0, height - bottom, width, bottom - top)
        val half = max(HALF_HEIGHT, HALF_WIDTH / aspect)
        camera.setProjection(Math.toDegrees(2 * atan(half / DISTANCE)), aspect, 1.0, 30.0, Camera.Fov.VERTICAL)
        if (renderer.beginFrame(target, time)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    fun destroy() {
        detach()
        loader.destroyAsset(model)
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        engine.destroyEntity(light)
        EntityManager.get().destroy(light)
        engine.destroyIndirectLight(indirect)
        engine.destroyTexture(surroundings)
        engine.destroyColorGrading(colors)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
    }

    /** Studio clair avec une grande lampe : ce que reflètent les yeux et le casque, de plus en plus flou par niveau. */
    private fun surroundings(): Texture {
        val texture = Texture.Builder().width(SIZE).height(SIZE).levels(LEVELS).sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.RGBA8).build(engine)
        for (level in 0 until LEVELS) {
            val size = SIZE shr level
            val sharpness = 90f / (1 shl level).toFloat().pow(1.4f)
            val pixels = ByteBuffer.allocateDirect(size * size * 4 * 6)
            for (face in 0..5) for (row in 0 until size) for (column in 0 until size) {
                val s = 2 * (column + 0.5f) / size - 1
                val t = 1 - 2 * (row + 0.5f) / size
                val (x, y, z) = when (face) {
                    0 -> Triple(1f, t, -s)
                    1 -> Triple(-1f, t, s)
                    2 -> Triple(s, 1f, -t)
                    3 -> Triple(s, -1f, t)
                    4 -> Triple(s, t, 1f)
                    else -> Triple(-s, t, -1f)
                }
                val length = sqrt(x * x + y * y + z * z)
                fun lamp(lx: Float, ly: Float, lz: Float) = max(0f, (x * lx + y * ly + z * lz) / length).pow(sharpness)
                val value = 0.30f + 0.22f * y / length + 0.60f * lamp(-0.52f, 0.60f, 0.61f) + 0.35f * lamp(0.80f, 0.25f, 0.55f)
                val byte = (value.coerceIn(0f, 1f) * 255).toInt().toByte()
                repeat(3) { pixels.put(byte) }
                pixels.put(-1)
            }
            pixels.flip()
            texture.setImage(engine, level, 0, 0, 0, size, size, 6, Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE))
        }
        return texture
    }

    private companion object {
        init { Filament.init(); Gltfio.init() }

        const val DISTANCE = 9.0
        const val HALF_HEIGHT = 1.75
        const val HALF_WIDTH = 1.45
        const val SIZE = 64
        const val LEVELS = 7

        fun ByteArray.direct(): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).put(this).also { it.flip() }
    }
}
