package com.claude.clipador

import android.app.*
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.*
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.os.Process
import android.provider.MediaStore
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class Sample(val data: ByteArray, val pts: Long, val flags: Int)

class RecorderService : Service() {
    companion object { @Volatile var running = false }

    private val window = 30_000_000L
    private val lock = Any()
    private val saving = AtomicBoolean(false)
    private val video = ArrayDeque<Sample>()
    private val audio = ArrayDeque<Sample>()
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private val records = mutableListOf<AudioRecord>()
    private val threads = mutableListOf<Thread>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            // ignora toques repetidos enquanto um clipe ainda está sendo salvo
            "SAVE" -> if (saving.compareAndSet(false, true)) thread {
                // prioridade baixa para salvar sem disputar com o jogo
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                try { Bubble.result(save()) } finally { saving.set(false) }
            }
            "STOP" -> stopSelf()
            else -> if (intent != null && !running) {
                try { begin(intent) } catch (e: Exception) {
                    toast("Erro ao iniciar: ${e.message}")
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun toast(msg: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show() }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("rec", "Gravação", NotificationManager.IMPORTANCE_LOW))
        fun action(name: String, label: String, id: Int) = Notification.Action.Builder(
            null, label, PendingIntent.getService(this, id,
                Intent(this, RecorderService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this, "rec")
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("Claude Clipador gravando")
            .setOngoing(true)
            .addAction(action("SAVE", "Salvar 30s", 1))
            .addAction(action("STOP", "Parar", 2))
            .build()
    }

    private fun begin(i: Intent) {
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        startForeground(1, notification(), type)

        @Suppress("DEPRECATION")
        val data = i.getParcelableExtra<Intent>("data")!!
        val mp = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(i.getIntExtra("code", 0), data)!!
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(Looper.getMainLooper()))

        val m = resources.displayMetrics
        val scale = i.getIntExtra("res", 720).toFloat() / minOf(m.widthPixels, m.heightPixels)
        val w = (m.widthPixels * scale).toInt() / 16 * 16
        val h = (m.heightPixels * scale).toInt() / 16 * 16
        val fps = i.getIntExtra("fps", 30)

        val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, i.getIntExtra("bitrate", 4) * 1_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setFloat("max-fps-to-encoder", fps.toFloat())
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / fps)
        }
        val vc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoCodec = vc
        vc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = vc.createInputSurface()
        vc.start()
        display = mp.createVirtualDisplay("clip", w, h, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null)

        setupAudio(mp, i.getIntExtra("audio", 1))
        running = true
        threads += thread {
            while (running) drain(vc, video, 100_000) { videoFormat = it }
        }
        threads += thread { audioLoop() }
    }

    private fun setupAudio(mp: MediaProjection, mode: Int) {
        val format = AudioFormat.Builder().setSampleRate(44100)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        if (mode != 1) records += AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC)
            .setAudioFormat(format).setBufferSizeInBytes(32768).build()
        if (mode != 0) {
            val config = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
            records += AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
                .setAudioFormat(format).setBufferSizeInBytes(32768).build()
        }
        val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4096)
        }
        val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioCodec = ac
        ac.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        ac.start()
    }

    private fun audioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val codec = audioCodec ?: return
        records.forEach { it.startRecording() }
        val chunk = ShortArray(1024)
        val mix = IntArray(1024)
        var last = 0L
        while (running) {
            mix.fill(0)
            for (r in records) {
                val n = r.read(chunk, 0, chunk.size)
                for (k in 0 until n) mix[k] += chunk[k].toInt()
            }
            val index = codec.dequeueInputBuffer(10_000)
            if (index >= 0) {
                val buf = codec.getInputBuffer(index)!!
                buf.clear()
                val shorts = buf.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                for (v in mix) shorts.put(v.coerceIn(-32768, 32767).toShort())
                last = maxOf(last + 1, System.nanoTime() / 1000 - 1024 * 1_000_000L / 44100)
                codec.queueInputBuffer(index, 0, 2048, last, 0)
            }
            drain(codec, audio, 0) { audioFormat = it }
        }
    }

    private fun drain(codec: MediaCodec, queue: ArrayDeque<Sample>, timeout: Long, onFormat: (MediaFormat) -> Unit) {
        val info = MediaCodec.BufferInfo()
        var wait = timeout
        while (true) {
            val index = codec.dequeueOutputBuffer(info, wait)
            wait = 0
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(lock) { onFormat(codec.outputFormat) }
                continue
            }
            if (index < 0) return
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val buf = codec.getOutputBuffer(index)!!
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                val bytes = ByteArray(info.size)
                buf.get(bytes)
                synchronized(lock) {
                    queue.addLast(Sample(bytes, info.presentationTimeUs, info.flags))
                    // 3s de folga para sempre haver um quadro-chave antes do corte
                    while (info.presentationTimeUs - queue.first().pts > window + 3_000_000) queue.removeFirst()
                }
            }
            codec.releaseOutputBuffer(index, false)
        }
    }

    // Copia o buffer sem limpar: a gravação continua
    private fun save(): Boolean {
        var v: List<Sample> = emptyList()
        var a: List<Sample> = emptyList()
        var vf: MediaFormat? = null
        var af: MediaFormat? = null
        synchronized(lock) {
            v = video.toList(); a = audio.toList(); vf = videoFormat; af = audioFormat
        }
        val videoF = vf
        if (v.isEmpty() || videoF == null) { toast("Ainda não há vídeo para salvar"); return false }
        val cut = v.last().pts - window
        val isKey = { s: Sample -> s.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 }
        var start = v.indexOfLast { isKey(it) && it.pts <= cut }
        if (start < 0) start = v.indexOfFirst(isKey)
        if (start < 0) return false
        val base = v[start].pts

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "clipe_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Clipador do Cold")
        }
        var uri: android.net.Uri? = null
        return try {
            val target = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
            uri = target
            contentResolver.openFileDescriptor(target, "rw")!!.use { fd ->
                val muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    val vt = muxer.addTrack(videoF)
                    val audioF = af
                    val at = if (audioF != null) muxer.addTrack(audioF) else -1
                    muxer.start()
                    val info = MediaCodec.BufferInfo()
                    fun write(track: Int, s: Sample) {
                        info.set(0, s.data.size, s.pts - base, s.flags)
                        muxer.writeSampleData(track, java.nio.ByteBuffer.wrap(s.data), info)
                    }
                    for (k in start until v.size) write(vt, v[k])
                    if (at >= 0) a.forEach { if (it.pts >= base) write(at, it) }
                    muxer.stop()
                } finally {
                    muxer.release()
                }
            }
            toast("Clipe salvo em Clipador do Cold")
            true
        } catch (e: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            toast("Erro ao salvar: ${e.message}")
            false
        }
    }

    override fun onDestroy() {
        running = false
        Bubble.hide()
        // encerra fora da thread principal para a tela não congelar ao parar
        thread {
            threads.forEach { it.join(1000) }
            display?.release()
            records.forEach { it.release() }
            listOfNotNull(videoCodec, audioCodec).forEach { it.release() }
            projection?.stop()
        }
        super.onDestroy()
    }
}
