package dev.plane

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*

class PlaneTile: TileService() {
    override fun onClick() {
        super.onClick()
        startActivityAndCollapse(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }
}

class MainActivity : ComponentActivity() {
    private val pilot: Pilot by viewModels()
    private var share = false
    private var pendingPair: Pairing? = null
    private val lan = "android.permission.ACCESS_LOCAL_NETWORK"
    private val calendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) pilot.refresh() else Voice.error="Calendar permission was declined. You can still use other tasks."
    }
    private val network = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) Voice.pair=pendingPair else Voice.error="Local network permission is required to pair."
        pendingPair=null
    }
    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK && it.data != null && Voice.pair!=null) begin(it.data)
        else Voice.error="Screen sharing cancelled. Your mic is off."
    }
    private val mic = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        when {
            !granted(Manifest.permission.RECORD_AUDIO) -> Voice.error="Microphone access is off. Type a request instead."
            !granted(Manifest.permission.POST_NOTIFICATIONS) -> Voice.error="Allow notifications so Stop is available outside Plane."
            share && Voice.pair!=null -> screen.launch(checkNotNull(getSystemService(MediaProjectionManager::class.java)).createScreenCaptureIntent())
            else -> begin(null)
        }
    }
    private fun granted(name:String)=checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED

    private fun begin(data: Intent?) {
        Voice.stop()
        Voice.active=true
        Voice.error=""
        runCatching {
            val intent = Intent(this,VoiceService::class.java)
            if (data!=null) intent.putExtra("projection",data)
            startForegroundService(intent)
        }.onFailure {
            Voice.stop()
            Voice.error="Return to Plane and start the microphone again."
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            Plane(pilot,
                onCalendar={ calendar.launch(Manifest.permission.READ_CALENDAR) },
                onPair={ pair ->
                    Voice.stop()
                    if (Build.VERSION.SDK_INT >= 37 && !granted(lan)) {
                        pendingPair=pair
                        network.launch(lan)
                    } else Voice.pair=pair
                },
                onListen={ visual ->
                    if (Voice.active) {
                        Voice.stop()
                        pilot.caption=""
                    } else {
                        share=visual
                        mic.launch(arrayOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))
                    }
                })
        }
    }

    override fun onResume() {
        super.onResume()
        pilot.launch = { intent -> runCatching { startActivity(intent) }.isSuccess }
    }

    override fun onPause() {
        pilot.launch = null
        if (pilot.panel == Panel.REVIEW) pilot.edit()
        super.onPause()
    }
}
