package com.claude.clipador

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object Updater {
    private const val API = "https://kkiqfepxrkdjkjknnjoz.supabase.co/rest/v1/app_version?select=*&id=eq.1"
    private const val KEY = "sb_publishable_Dame9qzZt-41FOlDOVPKLA_shg1XiRS"
    private const val ACTION = "com.claude.clipador.INSTALL"

    @Volatile var blocked = false
        private set
    private var dialog: AlertDialog? = null
    @Volatile private var downloading = false
    private var registered = false

    @Suppress("DEPRECATION")
    private fun installed(c: Context) =
        c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode

    // sem internet, o app abre normalmente
    fun check(a: Activity) = thread {
        try {
            val con = URL(API).openConnection() as HttpURLConnection
            con.connectTimeout = 8000
            con.readTimeout = 8000
            con.setRequestProperty("apikey", KEY)
            val row = JSONArray(con.inputStream.bufferedReader().use { it.readText() }).getJSONObject(0)
            val url = row.getString("apk_url")
            blocked = row.getLong("version_code") > installed(a) && url.startsWith("https://")
            if (blocked) a.runOnUiThread { show(a, url, row.getString("version_name"), row.getString("notes")) }
        } catch (_: Exception) { }
    }

    private fun show(a: Activity, url: String, name: String, notes: String) {
        if (a.isFinishing || a.isDestroyed || dialog?.isShowing == true) return
        val d = AlertDialog.Builder(a)
            .setTitle("Atualização $name disponível")
            .setMessage(notes.ifBlank { "Atualize para continuar usando o app." })
            .setCancelable(false)
            .setPositiveButton("Atualizar", null)
            .show()
        dialog = d
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (!a.packageManager.canRequestPackageInstalls()) {
                a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
            } else if (!downloading) {
                downloading = true
                toast(a, "Baixando atualização...")
                download(a.applicationContext, url)
            }
        }
    }

    private fun toast(c: Context, msg: String) = Toast.makeText(c, msg, Toast.LENGTH_LONG).show()

    private fun download(c: Context, url: String) = thread {
        val installer = c.packageManager.packageInstaller
        var id = -1
        try {
            register(c)
            id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            installer.openSession(id).use { session ->
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 15000
                con.readTimeout = 30000
                session.openWrite("update.apk", 0, -1).use { out ->
                    con.inputStream.use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(c, id, Intent(ACTION).setPackage(c.packageName), flags)
                session.commit(status.intentSender)
            }
        } catch (e: Exception) {
            if (id >= 0) try { installer.abandonSession(id) } catch (_: Exception) { }
            android.os.Handler(c.mainLooper).post { toast(c, "Falha na atualização: ${e.message}") }
        } finally {
            downloading = false
        }
    }

    @Synchronized
    private fun register(c: Context) {
        if (registered) return
        val receiver = object : BroadcastReceiver() {
            @Suppress("DEPRECATION")
            override fun onReceive(context: Context, i: Intent) {
                val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else if (status != PackageInstaller.STATUS_SUCCESS) {
                    toast(context, "Atualização não instalada: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(receiver, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED)
        else c.registerReceiver(receiver, IntentFilter(ACTION))
        registered = true
    }
}
