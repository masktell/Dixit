package app.dixit.penguin

import android.content.Context
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import android.view.View
import app.dixit.core.penguin.MoodDirector
import app.dixit.core.penguin.PenguinMotion
import app.dixit.core.screen.ScreenState
import com.google.android.filament.android.UiHelper
import kotlin.math.exp

/** Manchot animé sur fond transparent. Ne calcule rien quand l'application n'est pas visible. */
class PenguinView(context: Context) : TextureView(context), Choreographer.FrameCallback {
    private val motion = PenguinMotion()
    private val director = MoodDirector()
    private var stage: PenguinStage? = null
    private var helper: UiHelper? = null
    private var running = false
    private var lastFrame = 0L

    private var state: ScreenState? = null
    private var top = -1f
    private var wantedTop = 0f
    private var wantedShare = 0f
    private var share = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** [top] : bord haut utilisable, en pixels. [share] : part de la hauteur où finit le manchot. */
    fun show(state: ScreenState, top: Int, share: Float) {
        this.state = state
        wantedTop = top.toFloat()
        if (this.top < 0f) this.top = wantedTop
        wantedShare = share
        if (this.share == 0f) this.share = share
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Sans 3D, la dictée doit continuer à fonctionner.
        val stage = try { PenguinStage(context.assets) } catch (e: Exception) {
            Log.w("Dixit", "Manchot impossible à afficher", e)
            return
        }
        this.stage = stage
        helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            isOpaque = false
            renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) = stage.attach(surface, swapChainFlags)
                override fun onDetachedFromSurface() = stage.detach()
                override fun onResized(width: Int, height: Int) = Unit
            }
            attachTo(this@PenguinView)
        }
        run(windowVisibility == View.VISIBLE)
    }

    override fun onDetachedFromWindow() {
        run(false)
        helper?.detach()
        helper = null
        stage?.destroy()
        stage = null
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        run(visibility == View.VISIBLE)
    }

    private fun run(wanted: Boolean) {
        val now = wanted && stage != null
        if (now == running) return
        running = now
        lastFrame = 0L
        if (now) Choreographer.getInstance().postFrameCallback(this) else Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(time: Long) {
        if (!running) return
        Choreographer.getInstance().postFrameCallback(this)
        // 60 images par seconde suffisent, même sur un écran plus rapide.
        if (time - lastFrame < MIN_FRAME_NS) return
        val seconds = if (lastFrame == 0L) 0f else (time - lastFrame) / 1e9f
        lastFrame = time
        val state = state ?: return
        val level = (state as? ScreenState.Listening)?.level ?: 0f
        val pose = motion.update(seconds, director.update(state, seconds), level)
        val step = 1 - exp(-7 * seconds)
        share += (wantedShare - share) * step
        top += (wantedTop - top) * step
        if (helper?.isReadyToRender == true) stage?.draw(pose, width, height, top.toInt(), (height * share).toInt(), time)
    }

    private companion object {
        const val MIN_FRAME_NS = 12_000_000L
    }
}
