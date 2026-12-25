package com.ducknet53.skydive.accessibility

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The SkyDive cursor: a black pointer (white outline so it stays visible on light screens)
 * that glides to the target with a fading trail and an action label chip, then rings the spot.
 * Shown through the accessibility overlay, so no extra permission is needed.
 * [moveTo] blocks the calling (agent) thread for the glide, but never the main thread,
 * and any failure simply skips the animation so the action still happens.
 */
internal class CursorOverlay(private val service: JarvisAccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private var view: View? = null
    @Volatile private var lastX = -1f
    @Volatile private var lastY = -1f

    /** Glides the cursor to (targetX, targetY) showing [label]; returns when it arrives. */
    fun moveTo(targetX: Float, targetY: Float, label: String = "") {
        runCatching {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                show(targetX, targetY, label, null)
                return
            }
            val latch = CountDownLatch(1)
            main.post { show(targetX, targetY, label, latch) }
            latch.await(1500, TimeUnit.MILLISECONDS)
        }
    }

    /** Sweeps the cursor from (x1, y1) to (x2, y2), for swipes and scrolls. */
    fun sweep(x1: Float, y1: Float, x2: Float, y2: Float, label: String = "") {
        lastX = x1; lastY = y1
        moveTo(x2, y2, label)
    }

    fun hide() {
        main.post {
            view?.let { if (it.isAttachedToWindow) runCatching { wm.removeViewImmediate(it) } }
            view = null
        }
    }

    private fun show(targetX: Float, targetY: Float, label: String, latch: CountDownLatch?) {
        hide()
        val dm = service.resources.displayMetrics
        val startX = if (lastX < 0) dm.widthPixels / 2f else lastX
        val startY = if (lastY < 0) dm.heightPixels / 2f else lastY
        var posX = startX; var posY = startY; var ripple = 0f
        val trail = mutableListOf<Pair<Float, Float>>()
        val cursor = object : View(service) {
            // Black body, thin white outline + soft shadow: visible on light and dark screens.
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                setShadowLayer(4f * density, 0f, 2f * density, 0x66000000)
            }
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.2f * density; strokeJoin = Paint.Join.ROUND
            }
            private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 3f * density
            }
            private val ringEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xB3FFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 5f * density
            }
            private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x59000000; style = Paint.Style.STROKE
                strokeWidth = 4f * density; strokeCap = Paint.Cap.ROUND
            }
            private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6000000.toInt() }
            private val chipText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 13f * density
            }

            override fun onDraw(canvas: Canvas) {
                if (trail.size > 1) {
                    val tp = Path().apply {
                        moveTo(trail[0].first, trail[0].second)
                        trail.drop(1).forEach { lineTo(it.first, it.second) }
                    }
                    canvas.drawPath(tp, trailPaint)
                }
                if (ripple > 0f) {
                    canvas.drawCircle(posX, posY, ripple, ringEdge)
                    canvas.drawCircle(posX, posY, ripple, ring)
                }
                if (label.isNotBlank()) {
                    val shown = label.take(28)
                    val tw = chipText.measureText(shown)
                    val left = (posX + 18 * density).coerceAtMost(width - tw - 24 * density)
                    val top = (posY + 30 * density).coerceAtMost(height - 44 * density)
                    canvas.drawRoundRect(left, top, left + tw + 20 * density, top + 30 * density,
                        15 * density, 15 * density, chipPaint)
                    canvas.drawText(shown, left + 10 * density, top + 20 * density, chipText)
                }
                // Solid black rounded arrow, tip at the exact tap point (posX, posY),
                // with a thin white halo so it reads on light and dark screens alike.
                val u = density
                val pts = listOf(
                    0f to 0f,        // tip (top-left)
                    25f to 19f,      // right wing
                    15.5f to 21.5f,  // notch
                    21f to 34f,      // tail, bottom right
                    14f to 37f,      // tail, bottom left
                    9.5f to 25f,     // inner left
                )
                val path = Path()
                // Rounded corners: run quadratic curves through the edge midpoints.
                fun mid(a: Pair<Float, Float>, b: Pair<Float, Float>) =
                    (a.first + b.first) / 2f to (a.second + b.second) / 2f
                val start = mid(pts.last(), pts.first())
                path.moveTo(posX + start.first * u, posY + start.second * u)
                for (i in pts.indices) {
                    val corner = pts[i]
                    val next = mid(corner, pts[(i + 1) % pts.size])
                    path.quadTo(
                        posX + corner.first * u, posY + corner.second * u,
                        posX + next.first * u, posY + next.second * u,
                    )
                }
                path.close()
                // White halo behind, then the solid black body, then a crisp white edge.
                val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; style = Paint.Style.STROKE
                    strokeWidth = 4f * u; strokeJoin = Paint.Join.ROUND
                    setShadowLayer(4f * u, 0f, 2f * u, 0x66000000)
                }
                canvas.drawPath(path, halo)
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }

            fun setPos(x: Float, y: Float, r: Float) { posX = x; posY = y; ripple = r; invalidate() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "SkyDive cursor"
        }
        try {
            wm.addView(cursor, params)
            view = cursor
        } catch (_: Exception) {
            latch?.countDown()
            return
        }
        val glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                val x = startX + (targetX - startX) * t
                val y = startY + (targetY - startY) * t
                trail.add(x to y); if (trail.size > 40) trail.removeAt(0)
                cursor.setPos(x, y, 0f)
            }
        }
        glide.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: Animator) {
                lastX = targetX; lastY = targetY
                val ringAnim = ValueAnimator.ofFloat(0f, 34f * density).apply {
                    duration = 220
                    addUpdateListener { va -> cursor.setPos(targetX, targetY, va.animatedValue as Float) }
                }
                ringAnim.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a2: Animator) {
                        latch?.countDown()
                        main.postDelayed({
                            if (view === cursor) hide()
                        }, 450)
                    }
                })
                ringAnim.start()
            }
        })
        glide.start()
    }
}
