package dev.plane

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.time.LocalDate

internal enum class Panel { HOME, WATCH, AGENDA, DRAFT, REVIEW, TASK, HELP, INFO, THINKING }

internal class Pilot(private val app: Application) : AndroidViewModel(app) {
    var panel by mutableStateOf(Panel.HOME)
        private set
    var input by mutableStateOf("")
    var caption by mutableStateOf("")
    var heard by mutableStateOf("")
    var title by mutableStateOf("")
    var note by mutableStateOf("")
    var paused by mutableStateOf(false)
    var draft by mutableStateOf("")
    var schedule by mutableStateOf<Schedule?>(null)
    var calendars by mutableStateOf<List<CalendarChoice>>(emptyList())
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var busy by mutableStateOf(false)
    var launch: ((Intent) -> Boolean)? = null
    var needsCalendar by mutableStateOf(false)
    private var revision = 0L
    private var loading: Job? = null
    private val store = CalendarStore(app.contentResolver)
    private var previous: Agenda? = null
    private var fromCalendar = false
    private var pending: Task? = null
    var proposed by mutableStateOf(false)
    private var partial = StablePrefix()
    private var started: Task? = null
    private var lastEdit = 0L
    var runningSince by mutableLongStateOf(0L)
        private set
    var elapsed by mutableLongStateOf(0L)
        private set
    var laps by mutableStateOf(listOf<Long>())
        private set

    fun watch(action: Task.Watch) {
        val now = SystemClock.elapsedRealtime()
        if (action != Task.Watch.SHOW && panel != Panel.WATCH && action != Task.Watch.START) {
            inform("Stopwatch", "Open the stopwatch first.")
            return
        }
        panel=Panel.WATCH
        previous=null
        note=""
        when (action) {
            Task.Watch.START -> if (runningSince==0L) runningSince=now
            Task.Watch.PAUSE -> if (runningSince!=0L) { elapsed += now-runningSince; runningSince=0L }
            Task.Watch.RESET -> if (runningSince==0L) { elapsed=0L; laps=emptyList() }
            Task.Watch.LAP,Task.Watch.LAP_AND_DRAFT -> {
                if (runningSince==0L) { note="Start the stopwatch before recording a lap."; return }
                laps = laps + (elapsed+now-runningSince)
                if (action==Task.Watch.LAP_AND_DRAFT) watch(Task.Watch.DRAFT)
            }
            Task.Watch.DRAFT -> {
                if (laps.isEmpty()) { note="Record a lap first."; return }
                draft="Lap ${laps.size} · ${watchTime(laps.last() - (laps.getOrNull(laps.size-2) ?: 0L))}"
                fromCalendar=false
                watch(Task.Watch.PAUSE)
                panel=Panel.DRAFT
            }
            Task.Watch.SHOW -> Unit
        }
    }

    init { Voice.receiver = ::words }

    override fun onCleared() {
        Voice.receiver = null
        Voice.stop()
        Voice.pair = null
    }

    private fun retire() {
        revision++
        loading?.cancel()
        busy = false
        pending = null
        proposed = false
        needsCalendar = false
        partial = StablePrefix()
        started = null
    }

    fun end() {
        Voice.stop()
        retire()
        caption = ""; heard = ""; input = ""; draft = ""; note = ""
        previous = null; schedule = null; paused = false; fromCalendar = false
        runningSince=0L; elapsed=0L; laps=emptyList()
        panel = Panel.HOME
    }

    fun pause() {
        if (panel == Panel.WATCH) watch(Task.Watch.PAUSE)
        retire()
        Voice.stop()
        caption = ""
        paused = true
        if (panel == Panel.REVIEW) panel = Panel.DRAFT
        if (panel == Panel.THINKING || panel == Panel.TASK) panel = Panel.HOME
    }

    fun resume() {
        paused = false
        if (panel == Panel.AGENDA) previous?.let { load(it) }
    }

    fun inform(label: String, detail: String) {
        title = label; note = detail; panel = Panel.INFO
    }

    private fun words(value: String, final: Boolean, whenMs: Long) {
        if (value in listOf("stop","stop plane","stop listening","cancel","end session")) {
            end(); return
        }
        if (whenMs <= lastEdit || paused) return
        caption = value
        if (!final) {
            val next = Commands.prefix(value,LocalDate.now())
            if (started is Task.Calendar && started != next) {
                retire()
                previous = null; schedule = null; panel = Panel.HOME
            }
            val action = partial.observe(next,whenMs) ?: return
            if (panel == Panel.REVIEW || panel == Panel.DRAFT || launch == null) return
            started = action
            when (action) {
                is Task.Calendar -> if (hasCalendar()) load(action.request)
                is Task.Launch -> open(action.app)
                else -> Unit
            }
            return
        }
        val early = started
        started = null; partial = StablePrefix(); caption = ""
        if (value.isNotBlank()) submit(value, early)
    }

    fun submit(value: String, early: Task? = null) {
        val text = value.trim()
        if (text.isBlank()) return
        val command = Commands.parse(text,LocalDate.now(), previous, draft.isNotBlank())
        if (command == Task.Stop) { end(); return }
        if (command == Task.Resume) { resume(); return }
        if (command == Task.Pause) { pause(); return }
        if (paused) return
        retire()
        lastEdit = SystemClock.elapsedRealtime()
        input = ""; heard = text; caption = ""
        when (command) {
            is Task.Watch -> watch(command)
            is Task.Calendar -> {
                if (early == command && schedule?.query == command.request) return
                load(command.request)
            }
            is Task.Launch -> {
                if (command == early) return
                previous = null
                if (command.app == Destination.MESSAGES && draft.isNotBlank()) review() else open(command.app)
            }
            is Task.Text -> {
                previous = null; fromCalendar = false; draft = command.value
                panel = Panel.DRAFT
            }
            Task.DraftReview -> review()
            is Task.Timer, is Task.Lookup -> {
                previous = null; pending = command; panel = Panel.TASK
                title = if (command is Task.Timer) "Set a timer" else if ((command as Task.Lookup).map) "Open Maps" else "Search the web"
                note = if (command is Task.Timer) "${command.seconds / 60} min ${command.seconds % 60} sec" else (command as Task.Lookup).query
            }
            Task.Help -> panel = Panel.HELP
            is Task.Clarify -> inform("One detail",command.question)
            Task.Unknown -> {
                val token = revision
                val choices = ModelChoice(LocalDate.now(),text)
                if (Voice.ask(choices.prompt()) { answer ->
                        if (revision == token && !paused) {
                            val option = choices.resolve(answer)
                            if (option == null) inform("Plane",answer)
                            else if (option.second == Task.Help) panel = Panel.HELP
                            else {
                                pending = option.second
                                proposed = true
                                panel = Panel.TASK
                                title = option.first
                                note = "Your paired model suggested this step. Continue to run it on your phone."
                            }
                        }
                    }) {
                    panel = Panel.THINKING
                } else if (Voice.connected && Voice.active) {
                    inform("Listening","Ask your paired model aloud, or try a local command.")
                } else {
                    inform("Try another request","I can open apps, check your schedule, set up timers, find places and draft messages. Connect a computer for open-ended questions.")
                }
            }
            else -> Unit
        }
    }

    private fun hasCalendar() = app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun choose(ids: Set<Long>) {
        selected = ids
        previous?.let { load(it) }
    }

    fun refresh() { previous?.let { load(it) } }

    private fun load(query: Agenda) {
        val token = ++revision
        loading?.cancel()
        previous = query; schedule = null; panel = Panel.AGENDA; note = ""
        fromCalendar = query.draft
        draft = ""
        needsCalendar = !hasCalendar()
        if (needsCalendar) return
        busy = true
        loading = viewModelScope.launch {
            try {
                val choices = withContext(Dispatchers.IO) { store.list() }
                if (token != revision) return@launch
                calendars = choices
                if (selected.isEmpty() && choices.size == 1) selected = setOf(choices.single().id)
                if (selected.isEmpty() || !choices.map { it.id }.containsAll(selected)) {
                    selected = emptySet()
                    note = if (choices.isEmpty()) "No visible calendars. Enable one in your calendar app and try again." else "Choose the calendars to check."
                    return@launch
                }
                val ids = selected
                val result = withContext(Dispatchers.IO) { store.read(query,ids) }
                if (token != revision) return@launch
                schedule = result
                if (query.draft) draft = result.draft()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (token == revision) note = "I couldn’t read the calendar. Check access and try again."
            } finally { if (token == revision) busy = false }
        }
    }

    fun composeSlot() {
        val s = schedule ?: return
        draft = s.draft()
        fromCalendar = true
        previous = s.query.copy(draft = true)
        panel = Panel.DRAFT
    }

    fun edit() { retire(); panel = Panel.DRAFT }
    fun review() {
        if (paused || draft.isBlank()) return
        retire()
        Voice.stop()
        panel = Panel.REVIEW
        val token = revision
        viewModelScope.launch {
            delay(30_000)
            if (revision == token && panel == Panel.REVIEW) edit()
        }
    }

    fun confirmDraft() {
        if (panel != Panel.REVIEW || paused || busy || draft.isBlank()) return
        val approved = draft
        val snapshot = schedule
        val ids = selected
        val token = ++revision
        busy = true
        loading = viewModelScope.launch {
            if (fromCalendar) {
                val current = runCatching {
                    withContext(Dispatchers.IO) { store.read(checkNotNull(snapshot).query,ids) }
                }.getOrNull()
                if (revision != token) return@launch
                if (current?.free == null || current.free != snapshot?.free || current.zone != snapshot?.zone) {
                    busy = false; draft = ""; schedule = null
                    inform("Availability changed","Please check your schedule again before sharing.")
                    return@launch
                }
            }
            if (revision != token || approved != draft || panel != Panel.REVIEW || paused) return@launch
            busy = false
            val it = Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")).putExtra("sms_body",approved)
            panel = Panel.DRAFT
            if (launch?.invoke(it) == true) inform("Handed off","Check the recipient and text in your messaging app. Plane didn’t send anything.")
            else { panel = Panel.DRAFT; Voice.error = "No messaging app available. Your draft is still here." }
        }
    }

    fun confirmTask() {
        if (panel != Panel.TASK || paused) return
        if (proposed) {
            val choice = pending
            retire()
            when (choice) {
                is Task.Calendar -> load(choice.request)
                is Task.Launch -> open(choice.app)
                is Task.Text -> { previous = null; fromCalendar = false; draft = choice.value; panel = Panel.DRAFT }
                else -> inform("Step expired","Try your request again.")
            }
            return
        }
        val intent = when (val task = pending) {
            is Task.Lookup -> Intent(Intent.ACTION_VIEW,Uri.parse(
                if (task.map) "geo:0,0?q=" + Uri.encode(task.query)
                else "https://www.google.com/search?q=" + Uri.encode(task.query)))
            is Task.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH,task.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI,false)
            else -> return
        }
        retire()
        Voice.stop()
        if (launch?.invoke(intent) == true) inform("Handed off","Check the next step in the destination app.")
        else inform("Couldn’t open the app","Install a compatible app and try again.")
    }

    private fun open(target: Destination) {
        val clock = if (target == Destination.CLOCK) app.packageManager.getLaunchIntentForPackage("com.android.deskclock") else null
        val intent = app.packageManager.getLaunchIntentForPackage(target.pkg) ?: clock ?: when(target) {
            Destination.CLOCK -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            Destination.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            Destination.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            Destination.CALCULATOR -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALCULATOR)
            Destination.MESSAGES -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_MESSAGING)
            else -> null
        }
        if (intent == null) inform("${target.label} unavailable","Check whether the app is installed.")
        else if (launch?.invoke(intent) == true) inform(target.label,"Launch requested. Come back to Plane for another task.")
        else if (target == Destination.CLOCK && launch != null) watch(Task.Watch.SHOW)
        else inform("Couldn’t launch ${target.label}","Return to Plane and try opening the app again.")
    }
}


internal fun watchTime(value: Long): String = java.lang.String.format(java.util.Locale.US,
    "%02d:%02d.%02d", value/60000, value/1000%60, value/10%100)
