package dev.plane

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.os.*
import androidx.compose.runtime.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

internal object Voice {
    val main = Handler(Looper.getMainLooper())
    var active by mutableStateOf(false)
    var connected by mutableStateOf(false)
    var sharing by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var error by mutableStateOf("")
    var reply by mutableStateOf("")
    var level by mutableFloatStateOf(0f)
    var pair by mutableStateOf<Pairing?>(null)
    var receiver: ((String,Boolean,Long)->Unit)? = null
    var service: VoiceService? = null
    private var typed: Realtime? = null
    fun ask(question: String, show: (String) -> Unit): Boolean {
        val host = pair ?: return false
        if (active) return false
        typed?.stop()
        lateinit var request: Realtime
        fun deliver(answer: String) = main.post {
            if (typed === request) { typed = null; request.stop(); show(answer) }
        }
        request = Realtime(host,"chat",question, text={ deliver(it) },
            error={ deliver("Couldn’t reach your paired model. Check the address and the host.") })
        typed = request
        request.start()
        main.postDelayed({ deliver("The paired computer didn’t respond in time.") },45_000)
        return true
    }
    fun stop() {
        typed?.stop(); typed=null
        active=false
        service?.finish()
        ready=false; connected=false; sharing=false; level=0f; reply=""
    }
}

class VoiceService: Service() {
    private val running = AtomicBoolean()
    private var session: Realtime? = null
    private var feed: ScreenFeed? = null
    private var capture: AudioRecord? = null
    private var player: AudioTrack? = null
    private val output = Executors.newSingleThreadExecutor()
    @Volatile private var audioEpoch = 0L
    @Volatile private var speakingUntil = 0L
    @Volatile private var lastInput = 0L
    private var closed = false
    private val handler = Handler(Looper.getMainLooper())
    private fun post(block: () -> Unit) { handler.post { if (running.get() && Voice.service === this) block() } }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if (intent?.action == "STOP" || !Voice.active || closed) {
            Voice.receiver?.invoke("stop",true,SystemClock.elapsedRealtime()+1)
            finish()
            return START_NOT_STICKY
        }
        if (!running.compareAndSet(false,true)) return START_NOT_STICKY
        Voice.service = this
        val host = Voice.pair
        val grant = intent?.getParcelableExtra("projection", Intent::class.java)
        try {
            val visual = grant!=null && host!=null
            val channel = "voice"
            checkNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
                NotificationChannel(channel,"Active sessions",NotificationManager.IMPORTANCE_LOW))
            val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val stop = PendingIntent.getService(this,2,Intent(this,VoiceService::class.java).setAction("STOP"),immutable)
            val open = PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),immutable)
            val notif = Notification.Builder(this,channel).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (visual) "Plane • Screen and microphone" else "Plane • Microphone on")
                .setContentText(host?.let { "Paired with ${it.ip}" } ?: "Processing on this phone")
                .setOngoing(true).setContentIntent(open).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(Notification.Action.Builder(null,"Stop",stop).build()).build()
            startForeground(11,notif,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                if (visual) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
            if (visual) {
                feed = ScreenFeed(this,checkNotNull(grant)) { if (running.get()) finish() }
                Voice.sharing = true
            }
            if (host!=null) {
                player = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                    .setBufferSizeInBytes(24000).setTransferMode(AudioTrack.MODE_STREAM).build()
                session = Realtime(host,if (visual) "video" else "audio",
                    ready={ post { Voice.connected = true } }, text={ post { Voice.reply = it } },
                    audio=::play, error={ post { Voice.error="Paired session ended. Check your host or switch to on-device mode."; finish() } })
                session?.start()
                handler.postDelayed({ if (running.get() && !Voice.connected) {
                    Voice.error="The host didn’t become ready. Check the relay and model."
                    finish()
                } },35_000)
            }
            lastInput = SystemClock.elapsedRealtime()
            Thread({ listen() },"plane-audio").start()
        } catch (_:Exception) {
            Voice.error="Couldn’t start a session. Check permissions and try again."
            finish()
        }
        return START_NOT_STICKY
    }

    private fun play(samples: FloatArray) {
        if (!running.get()) return
        val gen = audioEpoch
        runCatching {
            output.execute {
                val track = player ?: return@execute
                if (!running.get() || gen!=audioEpoch) return@execute
                runCatching {
                    speakingUntil = SystemClock.elapsedRealtime()+samples.size/24+250
                    track.play()
                    var offset = 0
                    while (offset < samples.size && gen == audioEpoch && running.get()) {
                        val written=track.write(samples,offset,minOf(960,samples.size-offset),AudioTrack.WRITE_BLOCKING)
                        if (written<=0) break
                        offset+=written
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        var recorder: AudioRecord? = null
        var echo: AcousticEchoCanceler? = null
        try {
            Transcriber(assets).use { asr ->
                if (!running.get()) return
                val size = AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
                val record = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,maxOf(size * 4,32000))
                recorder = record; capture = record
                if (AcousticEchoCanceler.isAvailable()) runCatching {
                    echo = AcousticEchoCanceler.create(record.audioSessionId)
                    echo?.enabled = true
                }
                val data = ShortArray(320)
                if (!running.get()) return
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                post { Voice.ready = true }
                var loud = 0
                var frames = 0
                val lock = checkNotNull(getSystemService(KeyguardManager::class.java))
                while (running.get()) {
                    val count = record.read(data,0,data.size)
                    if (!running.get()) break
                    check(count>0)
                    val now = SystemClock.elapsedRealtime()
                    var magnitude = 0
                    for (i in 0 until count) magnitude += abs(data[i].toInt())
                    val power = magnitude / count
                    loud = if (power > 950) loud+1 else 0
                    if (loud >= 3 && now < speakingUntil) {
                        audioEpoch++
                        speakingUntil = 0
                        runCatching { player?.pause(); player?.flush() }
                        session?.bargeIn()
                        post { Voice.reply = "" }
                    }
                    if (++frames%4==0) post { Voice.level = (power/3200f).coerceIn(0f,1f) }
                    session?.feed(data,count) { feed?.jpeg() }
                    asr.ingest(data,count) { words,end ->
                        if (words.isNotEmpty()) lastInput = now
                        if (words.isNotEmpty() || end) post { Voice.receiver?.invoke(words,end,now) }
                    }
                    if (now-lastInput > 90_000 || frames % 5 == 0 && lock.isDeviceLocked) {
                        post { finish() }
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            post { Voice.error="Audio input failed. You can still type commands."; finish() }
        } finally {
            runCatching { recorder?.stop() }
            recorder?.release()
            echo?.release()
        }
    }

    internal fun finish() {
        if (closed) return
        closed=true
        running.set(false)
        handler.removeCallbacksAndMessages(null)
        audioEpoch++
        runCatching { capture?.stop() }
        session?.stop()
        feed?.close()
        runCatching { player?.pause(); player?.flush() }
        output.shutdownNow()
        player?.release()
        if (Voice.service === this) {
            Voice.service=null; Voice.ready=false; Voice.connected=false; Voice.active=false
            Voice.sharing=false; Voice.level=0f
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { finish(); super.onDestroy() }
}
