package app.dixit.petrel

import android.content.res.AssetManager
import android.view.Surface
import app.dixit.core.petrel.PetrelRig
import com.google.android.filament.Box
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
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Le modèle, la lumière et la caméra. */
internal class PetrelStage(assets: AssetManager) {
    private val engine = Engine.create()
    private val renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera = engine.createCamera(cameraEntity)
    private val lights = IntArray(3) { EntityManager.get().create() }
    private val colors = ColorGrading.Builder().toneMapper(ToneMapper.Agx()).exposure(log2(1.25f)).build(engine)
    private val surroundings = surroundings()
    private val indirect = IndirectLight.Builder().reflections(surroundings).irradiance(2, ambient()).intensity(0.5f).build(engine)
    private val materials = UbershaderProvider(engine)
    private val loader = AssetLoader(engine, materials, EntityManager.get())
    private val model = checkNotNull(loader.createAsset(assets.open("petrel.glb").use { it.readBytes() }.direct()))
    /** Entités, et non instances : Filament renumérote les instances à chaque mise à jour des positions. */
    private val parts: List<Pair<Int, FloatArray>>
    private val rig: PetrelRig
    private var target: SwapChain? = null

    init {
        ResourceLoader(engine).apply { loadResources(model); destroy() }
        model.releaseSourceData()
        val transforms = engine.transformManager
        val entities = PetrelRig.names.associateWith { model.getFirstEntityByName(it) }
        rig = PetrelRig(entities.mapValues { (_, entity) -> transforms.getTransform(transforms.getInstance(entity), FloatArray(16)) })
        parts = rig.bones.map { (name, matrix) -> entities.getValue(name) to matrix }
        engine.renderableManager.run {
            for (entity in model.renderableEntities) {
                val part = getInstance(entity)
                // Les pièces bougent plus que leur boîte d'origine.
                setCulling(part, false)
                val name = model.getName(entity)
                val flat = name == "glint" || name == "shadow"
                // Les petites plumes posées sur la peau n'ajoutent rien à son ombre.
                setCastShadows(part, !flat && name != "mesh_feather" && name != "mesh_lid" && name != "mesh_eye")
                setReceiveShadows(part, !flat && name != "mesh_eye")
                if (!flat) setAxisAlignedBoundingBox(part, SPACE)
            }
        }
        scene.addEntities(model.entities)
        light()
        scene.indirectLight = indirect
        camera.setExposure(1f)
        view.scene = scene
        view.camera = camera
        view.setDynamicLightingOptions(1f, 30f)
        view.colorGrading = colors
        view.blendMode = View.BlendMode.TRANSLUCENT
        // Le plumage coûte cher en lissage : deux points par pixel suffisent, sans lissage supplémentaire.
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 2 }
        view.antiAliasing = View.AntiAliasing.NONE
        view.dithering = View.Dithering.NONE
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

    /** Dessine le pétrel entre les lignes [top] et [bottom] d'une surface de [width] sur [height] pixels. */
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
        val half = max(PetrelRig.HALF_HEIGHT.toDouble(), HALF_WIDTH / aspect)
        val middle = rig.middle.toDouble()
        camera.lookAt(EYE_X, middle + DISTANCE * 0.125 / SLOPE, EYE_Z, AIM_X, middle, AIM_Z, 0.0, 1.0, 0.0)
        camera.setProjection(Math.toDegrees(2 * atan(half / DISTANCE / rig.zoom)), aspect, 1.0, 30.0, Camera.Fov.VERTICAL)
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
        for (light in lights) {
            engine.destroyEntity(light)
            EntityManager.get().destroy(light)
        }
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

    /** Une lampe chaude devant, avec ses ombres ; deux lampes lointaines derrière dessinent le contour, l'une chaude, l'autre bleutée. */
    private fun light() {
        val shadows = LightManager.ShadowOptions().apply { mapSize = 1024; normalBias = 1.2f; constantBias = 0.002f }
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 0.93f, 0.84f).intensity(3.2f).direction(4.049f, -3.4f, -0.480f)
            .castShadows(true).shadowOptions(shadows).build(engine, lights[0])
        lamp(lights[1], floatArrayOf(1f, 0.90f, 0.78f), 2.4f, floatArrayOf(3.920f, 2.5f, -0.927f))
        lamp(lights[2], floatArrayOf(0.55f, 0.74f, 1f), 1.5f, floatArrayOf(-0.755f, 1.8f, -4.067f))
        scene.addEntities(lights)
    }

    /** Filament n'accepte qu'une lumière directionnelle : placée loin, une lampe éclaire comme si elle l'était. */
    private fun lamp(entity: Int, color: FloatArray, intensity: Float, from: FloatArray) {
        val far = FAR / sqrt(from[0] * from[0] + from[1] * from[1] + from[2] * from[2])
        LightManager.Builder(LightManager.Type.POINT).color(color[0], color[1], color[2]).intensityCandela(intensity * FAR * FAR)
            .falloff(FAR * 10).position(from[0] * far, 1.1f + from[1] * far, 0.3f + from[2] * far).build(engine, entity)
    }

    /** Studio clair avec une grande lampe : ce que reflètent les yeux et le casque, de plus en plus flou par niveau. */
    private fun surroundings(): Texture {
        val texture = Texture.Builder().width(SIZE).height(SIZE).levels(LEVELS).sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.RGBA16F).build(engine)
        val color = FloatArray(3)
        for (level in 0 until LEVELS) {
            val size = SIZE shr level
            val pixels = ByteBuffer.allocateDirect(size * size * 16 * 6).order(ByteOrder.nativeOrder())
            eachDirection(size) { x, y, z, _ ->
                studio(x, y, z, level / (LEVELS - 1f), color)
                for (value in color) pixels.putFloat(value)
                pixels.putFloat(1f)
            }
            pixels.flip()
            texture.setImage(engine, level, 0, 0, 0, size, size, 6, Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.FLOAT))
        }
        return texture
    }

    /** Lumière reçue du studio selon l'orientation : moyenne, puis variation selon Y, Z et X. */
    private fun ambient(): FloatArray {
        val result = FloatArray(12)
        val color = FloatArray(3)
        var total = 0f
        eachDirection(SIZE) { x, y, z, weight ->
            studio(x, y, z, 0f, color)
            total += weight
            for (i in 0..2) {
                result[i] += weight * color[i]
                result[3 + i] += 2 * weight * y * color[i]
                result[6 + i] += 2 * weight * z * color[i]
                result[9 + i] += 2 * weight * x * color[i]
            }
        }
        for (i in result.indices) result[i] /= total
        return result
    }

    private companion object {
        init { Filament.init(); Gltfio.init() }

        const val DISTANCE = 7.2
        const val SLOPE = 1.00778
        const val HALF_WIDTH = 1.24
        // Vu de trois quarts, le pétrel un peu à gauche du centre.
        const val AIM_X = 0.0766
        const val AIM_Z = 0.0643
        const val EYE_X = AIM_X - 0.6428 * DISTANCE / SLOPE
        const val EYE_Z = AIM_Z + 0.7660 * DISTANCE / SLOPE
        const val FAR = 20f
        const val SIZE = 64
        const val LEVELS = 7
        /** Place occupée par le pétrel, pour régler la finesse de son ombre. */
        val SPACE = Box(0f, 1.15f, 0f, 0.9f, 1.25f, 1.3f)

        fun ByteArray.direct(): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).put(this).also { it.flip() }

        /** Parcourt les six faces d'un cube ; le dernier nombre est la part de la sphère couverte. */
        inline fun eachDirection(size: Int, use: (Float, Float, Float, Float) -> Unit) {
            for (face in 0..5) for (row in 0 until size) for (column in 0 until size) {
                val s = 2 * (column + 0.5f) / size - 1
                val t = 1 - 2 * (row + 0.5f) / size
                val n = 1 / sqrt(1 + s * s + t * t)
                val weight = n * n * n
                when (face) {
                    0 -> use(n, t * n, -s * n, weight)
                    1 -> use(-n, t * n, s * n, weight)
                    2 -> use(s * n, n, -t * n, weight)
                    3 -> use(s * n, -n, t * n, weight)
                    4 -> use(s * n, t * n, n, weight)
                    else -> use(-s * n, t * n, -n, weight)
                }
            }
        }

        val horizon = floatArrayOf(0.80f, 0.76f, 0.72f)
        val ceiling = floatArrayOf(0.50f, 0.54f, 0.60f)
        val wall = floatArrayOf(0.36f, 0.35f, 0.35f)
        val floor = floatArrayOf(0.14f, 0.14f, 0.16f)
        val glow = floatArrayOf(9f, 8.28f, 7.2f)

        /** Lumière venant d'une direction. [blur] : de 0, net, à 1, tout à fait flou. */
        fun studio(x: Float, y: Float, z: Float, blur: Float, color: FloatArray) {
            val up = smooth(-0.001f - blur, 0.001f + blur, y)
            val high = smooth(0f, 0.35f + blur, y)
            val low = smooth(0f, 0.30f + blur, -y)
            val spread = 0.012f + blur * blur
            val lamp = 0.012f / spread * exp(-(1 - (-0.7757f * x + 0.6131f * y + 0.1494f * z)) / spread)
            for (i in 0..2) {
                val above = horizon[i] + (ceiling[i] - horizon[i]) * high
                val below = wall[i] + (floor[i] - wall[i]) * low
                color[i] = below + (above - below) * up + glow[i] * lamp
            }
        }

        fun smooth(from: Float, to: Float, x: Float) = min(1f, max(0f, (x - from) / (to - from))).let { it * it * (3 - 2 * it) }
    }
}
