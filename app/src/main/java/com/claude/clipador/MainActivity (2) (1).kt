package com.claude.clipador
import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*

class MainActivity : Activity() {
private lateinit var res: Spinner
private lateinit var fps: Spinner
private lateinit var audio: Spinner
private lateinit var bitrate: Spinner
private lateinit var startButton: Button
private lateinit var saveButton: Button
private lateinit var notice: TextView

override fun onCreate(state: Bundle?) {
super.onCreate(state)
val box = LinearLayout(this)
box.orientation = LinearLayout.VERTICAL
box.setPadding(48, 120, 48, 48)
fun text(value: String) = TextView(this).apply { text = value; box.addView(this) }
fun spinner(label: String, items: List<String>, def: Int): Spinner {
text(label)
val s = Spinner(this)
s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
s.setSelection(def)
box.addView(s)
return s
}
fun button(label: String, action: () -> Unit) =
Button(this).apply { text = label; setOnClickListener { action() }; box.addView(this) }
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

// Aparelho e configuração recomendada (estimativa pela memória RAM)
val mem = ActivityManager.MemoryInfo()
getSystemService(ActivityManager::class.java).getMemoryInfo(mem)
val gb = mem.totalMem / 1073741824.0
val rec = when {
gb < 3.5 -> listOf("480", "30", "2")
gb < 5.5 -> listOf("540", "30", "3")
gb < 7.5 -> listOf("720", "30", "4")
else -> listOf("720", "60", "6")
}
text("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}\nAndroid ${Build.VERSION.RELEASE}\n" +
"Recomendado: ${rec[0]}p, ${rec[1]} FPS, ${rec[2]} Mbps\n")
notice = text("")

val resList = listOf("1080", "720", "540", "480")
val fpsList = listOf("15", "30", "60")
val bitList = (2..8).map { it.toString() }
res = spinner("Resolução", resList, resList.indexOf(rec[0]))
fps = spinner("FPS", fpsList, fpsList.indexOf(rec[1]))
audio = spinner("Áudio", listOf("Microfone", "Interno", "Os dois"), 1)
bitrate = spinner("Bitrate (Mbps)", bitList, bitList.indexOf(rec[2]))
option("Cor da bolinha", "color", Bubble.colorNames, Bubble.colorNames.indices.toList(), 0)
option("Tamanho da bolinha", "size", Bubble.sizes.map { it.toString() }, Bubble.sizes, 56)
val levels = (0..100 step 10).toList()
option("Transparência da bolinha (0% = invisível)", "alpha", levels.map { "$it%" }, levels, 80)
startButton = button("Iniciar") { tapStart() }
saveButton = button("Salvar 30s") {
if (RecorderService.running) startService(Intent(this, RecorderService::class.java).setAction("SAVE"))
}
button("Parar") { stopService(Intent(this, RecorderService::class.java)) }
setContentView(ScrollView(this).apply { addView(box) })
}

override fun onResume() {
super.onResume()
applyState()
Updater.check(this) {
applyState()
if (Updater.outdated(this)) Updater.show(this)
}
}

// Retorna true se o uso está liberado
private fun applyState(): Boolean {
val old = Updater.outdated(this)
val maintenance = Updater.maintenance(this)
val free = !old && !maintenance
startButton.text = if (old) "Atualizar" else if (maintenance) "Em manutenção" else "Iniciar"
saveButton.visibility = if (free) View.VISIBLE else View.GONE
notice.text = if (maintenance) "App em manutenção. Tente mais tarde." else if (old) "Atualize para gravar." else ""
if (!free) stopService(Intent(this, RecorderService::class.java))
return free
}

private fun tapStart() {
startButton.isEnabled = false
Updater.check(this) {
startButton.isEnabled = true
if (applyState()) start() else if (Updater.outdated(this)) Updater.show(this)
}
}

private fun start() {
if (RecorderService.running) return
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
