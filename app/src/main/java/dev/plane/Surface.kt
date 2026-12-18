package dev.plane

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

private val Ink = Color(0xFF080C18)
private val Blue = Color(0xFF8BB8FF)
private val Faint = Color(0xFFA8B1C7)
private val Line = Color(0xFF2A3247)
private val Paper = Color(0xFF121929)
private val Mint = Color(0xFF79E2CE)
private val Rose = Color(0xFFFF9FAE)
private val corner = RoundedCornerShape(22.dp)
private val colors = darkColorScheme(background=Ink,surface=Paper,onSurface=Color.White,
    primary=Blue,onPrimary=Ink, secondary=Mint,outline=Line)

@Composable
internal fun Plane(p: Pilot,onCalendar:()->Unit,onPair:(Pairing)->Unit,onListen:(Boolean)->Unit) {
    MaterialTheme(colorScheme=colors) {
        var settings by remember { mutableStateOf(false) }
        val focus = LocalFocusManager.current
        val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)>0
        BackHandler(enabled=settings || p.panel!=Panel.HOME || Voice.active || p.paused) {
            if (settings) settings=false else p.end()
        }
        val submit:(String)->Unit = { focus.clearFocus(); p.submit(it) }
        Box(Modifier.fillMaxSize().background(Ink),contentAlignment=Alignment.TopCenter) {
            Column(Modifier.widthIn(max=620.dp).fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(start=23.dp,end=12.dp,top=6.dp,bottom=6.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Plane",fontSize=26.sp,color=Color.White,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.clip(CircleShape).clickable { settings=true }.background(Paper)
                        .padding(horizontal=13.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(if (Voice.pair==null || Voice.connected) Mint else Blue,CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(when { Voice.sharing -> "Sharing"; Voice.connected -> "Live"; Voice.pair!=null -> "Paired"; else -> "On device" },fontSize=12.sp,color=Color(0xFFE1E7F7))
                    }
                    IconButton({settings=true}) { Icon(Icons.Rounded.Tune,"Settings",tint=Faint) }
                }
                if (p.panel==Panel.HOME && !p.paused) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                        if (!keyboard) Flight(Voice.active)
                        Text(when {
                            Voice.connected -> "I’m listening"
                            Voice.ready -> "Listening…"
                            Voice.active -> "Getting ready…"
                            else -> "How can I help?"
                        },fontSize=32.sp,lineHeight=38.sp,letterSpacing=(-1).sp,fontWeight=FontWeight.SemiBold,
                            color=Color.White,textAlign=TextAlign.Center)
                        Text(when {
                            Voice.active && Voice.pair!=null && !Voice.connected -> "Connecting to your computer…"
                            Voice.active -> "Speak naturally. Say “stop” to end."
                            else -> "Say a task or type it below."
                        },fontSize=16.sp,color=Faint,modifier=Modifier.padding(8.dp))
                    }
                    if (!Voice.active && !keyboard) {
                        Column(Modifier.padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                            Suggestion(Icons.Rounded.CalendarMonth,Blue,"Find a free hour tomorrow") { submit("Find a free hour tomorrow") }
                            Suggestion(Icons.Rounded.ChatBubbleOutline,Mint,"Draft a message") { submit("New draft") }
                            Suggestion(Icons.Rounded.Timer,Color(0xFFC7ABFF),"Set a 10 minute timer") { submit("Set a timer for 10 minutes") }
                        }
                    }
                } else {
                    key(p.panel) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=12.dp),
                            verticalArrangement=Arrangement.spacedBy(15.dp)) {
                            if (p.heard.isNotBlank()) Text(p.heard,modifier=Modifier.align(Alignment.End)
                                .clip(corner).background(Color(0xFF1D3052)).padding(horizontal=18.dp,vertical=12.dp),
                                color=Color(0xFFE3ECFF),maxLines=5,overflow=TextOverflow.Ellipsis)
                            if (p.paused) {
                                Heading("Paused")
                                Hint("Your mic is off. Resume to continue with this task.")
                                Button({p.resume()}) { Text("Resume") }
                            } else Details(p,onCalendar,submit)
                        }
                    }
                }
                if (Voice.error.isNotEmpty()) {
                    Row(Modifier.padding(horizontal=18.dp).fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                        Text(Voice.error,Modifier.weight(1f),fontSize=14.sp,color=Rose)
                        IconButton({Voice.error=""}) { Icon(Icons.Rounded.Close,"Dismiss",tint=Rose) }
                    }
                }
                if (Voice.reply.isNotEmpty()) Text(Voice.reply.takeLast(360),Modifier.padding(horizontal=22.dp,vertical=6.dp),
                    color=Mint,fontSize=15.sp,maxLines=4,overflow=TextOverflow.Ellipsis)
                if (p.caption.isNotBlank()) Text(p.caption,Modifier.padding(horizontal=22.dp,vertical=6.dp),
                    color=Color.White,fontSize=18.sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                if (p.panel!=Panel.HOME || Voice.active || p.paused) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        if (!p.paused) TextButton({p.pause()}) { Icon(Icons.Rounded.Pause,null); Spacer(Modifier.width(5.dp)); Text("Pause") }
                        else Spacer(Modifier.width(1.dp))
                        TextButton({p.end()}) { Icon(Icons.Rounded.Stop,null,tint=Rose); Spacer(Modifier.width(5.dp)); Text("Stop",color=Rose) }
                    }
                } else Spacer(Modifier.height(21.dp))
                if (!p.paused) Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(bottom=14.dp)
                    .border(1.dp,Color(0xFF35415D),CircleShape).background(Color(0xFF161E31),CircleShape)
                    .padding(7.dp),verticalAlignment=Alignment.CenterVertically) {
                    IconButton({ submit("help") }) { Icon(Icons.Rounded.GridView,"Show commands",tint=Faint) }
                    BasicTextField(p.input,{ p.input=it.take(2000) },Modifier.weight(1f).padding(horizontal=5.dp),
                        singleLine=true,cursorBrush=SolidColor(Blue),textStyle=TextStyle(color=Color.White,fontSize=17.sp),
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
                        keyboardActions=KeyboardActions(onSend={submit(p.input)}),
                        decorationBox={ inner ->
                            Box { if(p.input.isEmpty()) Text("Ask Plane",color=Faint,fontSize=17.sp); inner() }
                        })
                    val send=p.input.isNotBlank()
                    val action = if (send) "Send request" else if (Voice.active) "Mute" else "Start listening"
                    Box(Modifier.size(52.dp).clip(CircleShape)
                        .background(Brush.linearGradient(if (Voice.active && !send)
                            listOf(Color(0xFFFF9DAA),Color(0xFFFF647C)) else listOf(Color(0xFF9DE2FF),Color(0xFF6A91FF))))
                        .clickable(onClickLabel=action) {
                            focus.clearFocus()
                            if (send) submit(p.input) else onListen(false)
                        },contentAlignment=Alignment.Center) {
                        Icon(if (send) Icons.Rounded.ArrowUpward else if (Voice.active) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            action,tint=Ink,modifier=Modifier.size(26.dp))
                    }
                }
            }
            if(settings) SettingsPanel({ settings=false },onPair,{settings=false; onListen(true)},{settings=false;submit("help")})
        }
    }
}

@Composable
private fun Flight(live:Boolean) {
    val transition = rememberInfiniteTransition(label="Flight")
    val phase by transition.animateFloat(0f,6.2831855f,infiniteRepeatable(tween(9500,easing=LinearEasing)),label="Phase")
    val pulse by animateFloatAsState(if (live) Voice.level else 0f,label="Level")
    Canvas(Modifier.fillMaxWidth().height(220.dp)) {
        val w = size.width
        val h = size.height
        val x = w/2
        val y = h * (.45f + .018f * sin(phase))
        drawCircle(Brush.radialGradient(listOf(Color(0x603164D7),Color(0x2313459D),Color.Transparent),
            Offset(x,y),h*.64f),h*.66f,Offset(x,y))
        repeat(28) { k ->
            val t = k/27f
            val line=Path()
            for(i in 0..144) {
                val u=i/144f
                val strength = sin(u*PI).toFloat()
                val height = h*(.12f + .12f*pulse)
                val cy = y + h*.14f + strength * height * sin(7.4f*u + 2.5f*t + phase) +
                    h*.18f*(t-.5f)*cos(5f*u - phase)*strength
                if(i==0) line.moveTo(0f,cy) else line.lineTo(w*u,cy)
            }
            drawPath(line,Brush.horizontalGradient(listOf(Color.Transparent,Color(0x804B7BFF),
                Color(0x905098FF),Color(0x905DDCFF),Color.Transparent)),style=Stroke(width=.7.dp.toPx()))
        }
        repeat(26) { k ->
            val u=((k * 127)%307)/307f
            val v=((k * 37)%97)/110f
            drawCircle(Blue.copy(alpha=.31f+.22f*sin(phase+k)),(if (k%4==0) 1.5f else .85f).dp.toPx(), Offset(w*u,h*(v+.06f)))
        }
        translate(x,y) {
            val d = minOf(h*.49f,w*.32f)
            fun fold(a:Float,b:Float,c:Float,e:Float,first:Color,last:Color) {
                val path = Path().apply { moveTo(d*.47f,-d*.45f); lineTo(d*a,d*b); lineTo(d*c,d*e);close() }
                drawPath(path,Brush.linearGradient(listOf(first,last),Offset(-d*.4f,d*.27f),Offset(d*.37f,-d*.4f)))
            }
            fold(-.17f,.035f,-.09f,.42f,Color(0xFF4670E7),Color(0xFF203D93))
            fold(-.09f,.42f,.11f,.205f,Color(0xFF86CAFF),Color.White)
            fold(-.54f,-.11f,-.17f,.035f,Color(0xFF92CCFF),Color.White)
            fold(-.075f,.115f,.205f,.45f,Color(0xFF427BFF),Color(0xFFEDF8FF))
        }
    }
}

@Composable
private fun Suggestion(icon:ImageVector,tint:Color,label:String,action:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(Paper)
        .border(1.dp,Color(0xFF20283C),RoundedCornerShape(19.dp)).clickable(onClick=action)
        .padding(horizontal=16.dp,vertical=15.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,tint=tint,modifier=Modifier.size(22.dp))
        Text(label,color=Color(0xFFEBEFFB),fontSize=16.sp,modifier=Modifier.padding(horizontal=14.dp).weight(1f))
        Icon(Icons.AutoMirrored.Rounded.ArrowForward,null,tint=Faint,modifier=Modifier.size(18.dp))
    }
}

@Composable private fun Heading(label:String) {
    Text(label,fontWeight=FontWeight.SemiBold,fontSize=26.sp,lineHeight=32.sp,letterSpacing=(-.6).sp,color=Color.White)
}
@Composable private fun Hint(label:String) { Text(label,color=Faint,fontSize=15.sp,lineHeight=22.sp) }

@Composable
private fun Details(p:Pilot,permission:()->Unit,submit:(String)->Unit) {
    when (p.panel) {
        Panel.WATCH -> {
            Heading("Stopwatch")
            var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
            val running = p.runningSince > 0L
            LaunchedEffect(p.runningSince) {
                while (running) {
                    now=android.os.SystemClock.elapsedRealtime()
                    kotlinx.coroutines.delay(50)
                }
            }
            val value = p.elapsed + (if (running) (now-p.runningSince).coerceAtLeast(0L) else 0L)
            Text(watchTime(value),fontSize=42.sp,color=Blue,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Button({p.watch(if (running) Task.Watch.PAUSE else Task.Watch.START)}) { Text(if (running) "Hold" else "Start") }
                OutlinedButton({p.watch(if (running) Task.Watch.LAP else Task.Watch.RESET)}) { Text(if (running) "Lap" else "Reset") }
            }
            if (p.note.isNotEmpty()) Hint(p.note)
            if (p.laps.isNotEmpty()) {
                TextButton({p.watch(Task.Watch.DRAFT)}) { Text("Draft last lap") }
                for (i in p.laps.indices.reversed()) {
                    Text("Lap ${i+1} · ${watchTime(p.laps[i] - (p.laps.getOrNull(i-1) ?: 0L))}",color=Color.White)
                }
            }
        }
        Panel.AGENDA -> {
            val s=p.schedule
            Heading(s?.day ?: "Your schedule")
            if (p.needsCalendar) {
                Hint("Allow read-only access to check busy times. Calendar records stay on this phone.")
                Button(permission) { Text("Allow calendar access") }
            } else {
                if (p.calendars.isNotEmpty()) {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton({expanded=true}) {
                            Text(if (p.selected.isEmpty()) "Choose calendars" else "${p.selected.size} selected")
                            Icon(Icons.Rounded.ExpandMore,null)
                        }
                        DropdownMenu(expanded,{ expanded=false }) {
                            p.calendars.forEach { cal ->
                                DropdownMenuItem(text={Text(cal.name)},leadingIcon={
                                    Checkbox(cal.id in p.selected,onCheckedChange=null)
                                },onClick={
                                    p.choose(if (cal.id in p.selected) p.selected-cal.id else p.selected+cal.id)
                                })
                            }
                        }
                    }
                }
                if (p.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (p.note.isNotEmpty()) { Hint(p.note); TextButton({p.refresh()}) { Text("Check again") } }
                if (s!=null) {
                    val interval = s.free
                    val from = s.query.date.atTime(s.query.after,0).atZone(s.zone).toInstant()
                    Column(Modifier.fillMaxWidth().background(Paper,corner).padding(18.dp), verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        Text(if (interval!=null) "First free ${s.query.minutes} minutes" else "No matching time",color=Mint,fontWeight=FontWeight.Medium)
                        if (interval!=null) Text(s.interval(interval),color=Color.White,fontSize=23.sp,fontWeight=FontWeight.Medium)
                        Hint("From ${s.time(from)} until 6 pm · ${s.zone.id}")
                        if (interval!=null) Button({p.composeSlot()}) { Text(if(p.draft.isEmpty()) "Draft a message" else "Edit draft") }
                    }
                    if (p.draft.isNotEmpty()) {
                        Text(p.draft,color=Color.White)
                        Button({p.review()}) { Text("Review message") }
                    }
                    Text("Busy times",color=Blue,fontWeight=FontWeight.Medium)
                    if (s.items.isEmpty()) Hint("No busy events on the selected calendars.")
                    s.items.forEach { event ->
                        Column {
                            Text(event.label,color=Color.White)
                            Hint(if(event.allDay) "All day" else s.interval(event.span))
                        }
                        HorizontalDivider(color=Line)
                    }
                }
            }
        }
        Panel.DRAFT -> {
            Heading("Message draft")
            Hint("Edit here. Choose a recipient in Messages.")
            OutlinedTextField(p.draft,{p.draft=it.take(2000)},Modifier.fillMaxWidth(),minLines=4,
                placeholder={Text("Write your message")},shape=corner)
            Button({p.review()},enabled=p.draft.isNotBlank()) { Text("Review message") }
        }
        Panel.REVIEW -> {
            Heading("Open in Messages?")
            Text(p.draft,Modifier.fillMaxWidth().background(Paper,corner).padding(18.dp),color=Color.White)
            Hint("This shares the text with a messaging app. You choose the recipient and tap Send there.")
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                OutlinedButton({p.edit()}) { Text("Edit") }
                Button({p.confirmDraft()},enabled=!p.busy) { Text("Open draft") }
            }
        }
        Panel.HELP -> {
            Heading("Try a command")
            Hint("Tap an example, or speak with the mic on.")
            listOf("Show tomorrow’s schedule","Find a free hour tomorrow after two and draft a text",
                "Open Clock","Show stopwatch","Set a timer for five minutes","Draft a message saying I’m on my way",
                "Directions to the airport","Search for weekend events").forEach {
                Suggestion(Icons.AutoMirrored.Rounded.ArrowForward,Blue,it) { submit(it) }
            }
            Hint("Open by name · "+Destination.entries.joinToString { it.label })
        }
        Panel.THINKING -> { Heading("Waiting for your computer"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        Panel.INFO, Panel.TASK -> {
            Heading(p.title)
            Hint(p.note)
            if (p.panel==Panel.TASK) {
                if (!p.proposed) Hint("The destination app will receive this request.")
                Button({p.confirmTask()}) { Text("Continue") }
            } else TextButton({p.end()}) { Text("New task") }
        }
        else -> Unit
    }
}

@Composable
private fun SettingsPanel(close:()->Unit, pair:(Pairing)->Unit, cast:()->Unit,help:()->Unit) {
    var code by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest=close,containerColor=Paper,title={Text("Plane settings")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            val host = Voice.pair
            if (host==null) {
                Text("On this phone",color=Mint,fontWeight=FontWeight.Bold)
                Hint("Speech and commands run locally. For live MiniCPM-o conversation, run the Plane relay on a trusted computer and paste its pairing code.")
                OutlinedTextField(code,{code=it.trim(); invalid=false},singleLine=true,
                    visualTransformation=PasswordVisualTransformation(),label={ Text("Pairing code") },isError=invalid,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
                if (invalid) Text("Check the complete code from the relay.",color=Rose)
                Hint("Pairing sends mic audio while listening and unmatched typed questions to that computer. Pairing lasts for this app session.")
                Button({
                    val info=runCatching { Pairing.parse(code) }.getOrNull()
                    if (info!=null) { pair(info);close() } else invalid=true
                },enabled=code.isNotBlank()) { Text("Pair computer") }
            } else {
                Text("Paired with ${host.ip}",color=Mint)
                Hint("Microphone audio goes to this computer. Your model server may record it. Check its privacy settings before use.")
                if (!Voice.active) {
                    Text("Live screen guidance",color=Blue)
                    Hint("The computer will see unredacted images of what you select in Android’s next dialog. Choose one non-sensitive app. Stop before opening passwords or private information.")
                    Button(cast) { Text("Share screen and speak") }
                }
                OutlinedButton({Voice.stop(); Voice.pair=null;close()}) { Text("Disconnect computer") }
            }
            HorizontalDivider(color=Line)
            TextButton(help) { Text("Browse commands") }
        }
    },confirmButton={TextButton(close) {Text("Done")}})
}
