package com.claude.clipador
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.TextView
import kotlin.math.abs

object Bubble {
private var view: TextView? = null
private var busy = false
private val handler = Handler(Looper.getMainLooper())
private val reset = Runnable { view?.text = "✂" }

fun show(c: Context) {
if (view != null) return
val wm = c.getSystemService(WindowManager::class.java)
val v = TextView(c)
val bg = GradientDrawable()
bg.shape = GradientDrawable.OVAL
bg.setColor(Color.argb(200, 30, 30, 30))
v.background = bg
v.gravity = Gravity.CENTER
v.textSize = 22f
v.setTextColor(Color.WHITE)
v.text = "✂"
val size = (56 * c.resources.displayMetrics.density).toInt()
val p = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
p.gravity = Gravity.TOP or Gravity.START
p.y = 300
var downX = 0f
var downY = 0f
var startX = 0
var startY = 0
v.setOnTouchListener { _, e ->
if (e.action == MotionEvent.ACTION_DOWN) {
downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y
} else if (e.action == MotionEvent.ACTION_MOVE) {
p.x = startX + (e.rawX - downX).toInt()
p.y = startY + (e.rawY - downY).toInt()
wm.updateViewLayout(v, p)
} else if (e.action == MotionEvent.ACTION_UP && abs(e.rawX - downX) < 20 && abs(e.rawY - downY) < 20 && !busy) {
busy = true
handler.removeCallbacks(reset)
v.text = "…"
c.startService(Intent(c, RecorderService::class.java).setAction("SAVE"))
}
true
}
wm.addView(v, p)
view = v
}

// O gravador avisa o resultado, sem precisar consultar a galeria
fun result(saved: Boolean) {
handler.post {
busy = false
handler.removeCallbacks(reset)
view?.text = if (saved) "✅" else "❌"
handler.postDelayed(reset, 2000)
}
}

fun hide() {
handler.post {
view?.let { it.context.getSystemService(WindowManager::class.java).removeView(it) }
view = null
busy = false
}
}
}
