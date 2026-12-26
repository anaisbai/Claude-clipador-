package com.claude.clipador
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.*
import android.widget.TextView
import kotlin.math.abs

object Bubble {
val colorNames = listOf("Preto", "Branco", "Vermelho", "Laranja", "Amarelo", "Verde", "Azul", "Roxo", "Rosa")
private val colors = listOf("#1E1E1E", "#FFFFFF", "#E53935", "#FB8C00", "#FDD835", "#43A047", "#1E88E5", "#8E24AA", "#EC407A")
val sizes = listOf(32, 40, 48, 56, 64, 72, 88)

private var view: TextView? = null
private var busy = false
private val handler = Handler(Looper.getMainLooper())
private val reset = Runnable { view?.text = "✂" }

fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("bubble", Context.MODE_PRIVATE)

// Aplica cor, tamanho e transparência (também com a bolinha já na tela)
private fun style(v: TextView, p: WindowManager.LayoutParams) {
val c = v.context
val s = prefs(c)
val color = s.getInt("color", 0).coerceIn(0, colors.lastIndex)
val dp = s.getInt("size", 56)
val bg = GradientDrawable()
bg.shape = GradientDrawable.OVAL
bg.setColor(Color.parseColor(colors[color]))
v.background = bg
v.setTextColor(if (color == 1 || color == 4) Color.BLACK else Color.WHITE)
v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp * 0.4f)
// 0% fica invisível, mas continua recebendo o toque
v.alpha = s.getInt("alpha", 80) / 100f
val px = (dp * c.resources.displayMetrics.density).toInt()
p.width = px
p.height = px
}

fun refresh() {
val v = view ?: return
val p = v.layoutParams as WindowManager.LayoutParams
style(v, p)
v.context.getSystemService(WindowManager::class.java).updateViewLayout(v, p)
}

fun show(c: Context) {
if (view != null) return
val wm = c.getSystemService(WindowManager::class.java)
val v = TextView(c)
v.gravity = Gravity.CENTER
v.text = "✂"
val p = WindowManager.LayoutParams(0, 0, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
p.gravity = Gravity.TOP or Gravity.START
p.y = 300
style(v, p)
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
