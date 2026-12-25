package com.claude.clipador
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.*
import android.widget.TextView
import kotlin.math.abs

object Bubble {
private var view: TextView? = null
private val handler = Handler(Looper.getMainLooper())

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
var limit = 0L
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
} else if (e.action == MotionEvent.ACTION_UP && abs(e.rawX - downX) < 20 && abs(e.rawY - downY) < 20 && limit == 0L) {
limit = System.currentTimeMillis() + 8000
v.text = "…"
c.startService(Intent(c, RecorderService::class.java).setAction("SAVE"))
}
true
}
wm.addView(v, p)
view = v
var started = false
var ticks = 0
handler.post(object : Runnable {
override fun run() {
ticks++
if (RecorderService.running) started = true
else if (started || ticks > 5) { wm.removeView(v); view = null; return }
val moved = move(c)
if (limit != 0L && (moved || System.currentTimeMillis() > limit)) {
v.text = if (moved) "✅" else "❌"
limit = 0L
handler.postDelayed({ v.text = "✂" }, 2000)
}
handler.postDelayed(this, 1000)
}
})
}

private fun move(c: Context): Boolean {
var moved = false
try {
val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
c.contentResolver.query(uri, arrayOf("_id"), "relative_path=? AND _size>0",
arrayOf("Movies/ClaudeClipador/"), null)?.use { cur ->
while (cur.moveToNext()) {
val values = ContentValues()
values.put("relative_path", "Movies/Clipador do Cold/")
val item = ContentUris.withAppendedId(uri, cur.getLong(0))
if (c.contentResolver.update(item, values, null, null) > 0) moved = true
}
}
} catch (e: Exception) { }
return moved
}
}
