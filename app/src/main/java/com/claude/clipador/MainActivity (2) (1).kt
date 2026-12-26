package com.claude.clipador
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*

class MainActivity : Activity() {
private lateinit var res: Spinner
private lateinit var fps: Spinner
private lateinit var audio: Spinner
private lateinit var bitrate: Spinner

override fun onCreate(state: Bundle?) {
super.onCreate(state)
val box = LinearLayout(this)
box.orientation = LinearLayout.VERTICAL
box.setPadding(48, 120, 48, 48)
fun spinner(label: String, items: List<String>, def: Int): Spinner {
box.addView(TextView(this).apply { text = label })
val s = Spinner(this)
s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
s.setSelection(def)
box.addView(s)
return s
}
fun button(label: String, action: () -> Unit) {
box.addView(Button(this).apply { text = label; setOnClickListener { action() } })
}
fun option(label: String, key: String, names: List<String>, values: List<Int>, def: Int) {
val saved = Bubble.prefs(this).getInt(key, def)
val s = spinner(label, names, values.indexOf(saved).coerceAtLeast(0))
s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
override fun onItemSelected(parent: AdapterView<*>?, v: View?, pos: Int, id: Long) {
Bubble.prefs(this@MainActivity).edit().putInt(key, values[pos]).apply()
Bubble.refresh()
}
override fun onNothingSelected(parent: AdapterView<*>?) {}
}
}
res = spinner("Resolução", listOf("1080", "720", "540", "480"), 2)
fps = spinner("FPS", listOf("15", "30", "60"), 1)
audio = spinner("Áudio", listOf("Microfone", "Interno", "Os dois"), 1)
bitrate = spinner("Bitrate (Mbps)", (2..8).map { it.toString() }, 1)
option("Cor da bolinha", "color", Bubble.colorNames, Bubble.colorNames.indices.toList(), 0)
option("Tamanho da bolinha", "size", Bubble.sizes.map { it.toString() }, Bubble.sizes, 56)
val levels = (0..100 step 10).toList()
option("Transparência da bolinha (0% = invisível)", "alpha", levels.map { "$it%" }, levels, 80)
button("Iniciar") { start() }
button("Salvar 30s") {
if (RecorderService.running) startService(Intent(this, RecorderService::class.java).setAction("SAVE"))
}
button("Parar") { stopService(Intent(this, RecorderService::class.java)) }
setContentView(ScrollView(this).apply { addView(box) })
}

override fun onResume() {
super.onResume()
Updater.check(this)
}

private fun start() {
if (RecorderService.running) return
if (Updater.blocked) {
Updater.check(this)
return
}
if (!Settings.canDrawOverlays(this)) {
startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
return
}
if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != 0) {
requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS), 1)
return
}
val mpm = getSystemService(MediaProjectionManager::class.java)
startActivityForResult(mpm.createScreenCaptureIntent(), 2)
}

override fun onActivityResult(request: Int, result: Int, data: Intent?) {
if (request != 2 || result != RESULT_OK || data == null) return
startForegroundService(Intent(this, RecorderService::class.java)
.putExtra("code", result)
.putExtra("data", data)
.putExtra("res", res.selectedItem.toString().toInt())
.putExtra("fps", fps.selectedItem.toString().toInt())
.putExtra("audio", audio.selectedItemPosition)
.putExtra("bitrate", bitrate.selectedItem.toString().toInt()))
Bubble.show(applicationContext)
}
}
