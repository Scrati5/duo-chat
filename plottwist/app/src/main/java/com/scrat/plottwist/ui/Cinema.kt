package com.scrat.plottwist.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as MediaPlayerApi
import androidx.media3.exoplayer.ExoPlayer
import com.scrat.plottwist.R
import com.scrat.plottwist.Repo
import com.scrat.plottwist.data.*
import com.scrat.plottwist.live.*
import com.scrat.plottwist.media.*
import kotlinx.coroutines.*
import java.io.File

private enum class Beat { LOADING, FILM, ASKING, THINKING, LIVE, CHOICE, ENDED, FAILED }

/** Plays an original: filmed scenes that stop when a character waits for the viewer's own words. */
@Composable
fun CinemaScreen(route: Route.Cinema, back: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val o = remember(route.id) { Repo.original(route.id) } ?: return
    val st by Repo.state.collectAsState()
    var j by remember { mutableStateOf(Repo.journey(o.id)) }
    var beat by remember { mutableStateOf(Beat.LOADING) }
    var line by remember { mutableStateOf<Original.Line?>(null) }
    var caption by remember { mutableStateOf("") }
    var who by remember { mutableStateOf('L') }
    var run by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) } // the character has answered and the viewer may go on talking
    var answer by remember { mutableStateOf<CompletableDeferred<String?>?>(null) }
    var cutIn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) } // typing or speaking, so nothing moves on by itself
    val sound = remember { Sound(ctx) }
    val exo = remember { ExoPlayer.Builder(ctx).build() }
    val talk = remember { Talk(ctx, o) }
    val brain = remember { Brain(ctx, st.settings.key.takeIf { it.isNotBlank() && st.settings.aiStory }) }
    val view = LocalView.current
    val ep = o.episodes.getValue(j.now)
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        val l = object : MediaPlayerApi.Listener { override fun onPlayerError(e: PlaybackException) { Log.i("PTTEST", "player error $e"); if (exo.hasNextMediaItem()) { exo.seekToNextMediaItem(); exo.prepare() } } }
        exo.addListener(l)
        onDispose { view.keepScreenOn = false; exo.release(); sound.close(); CoroutineScope(Dispatchers.Default).launch { runCatching { talk.close() }; brain.close() } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { paused = true }
    LaunchedEffect(paused) { if (paused) { sound.pause(); exo.pause() } else { sound.resume(); if (beat != Beat.LOADING) exo.play() } }

    fun remember(name: String, text: String) { j = j.say("$name: $text") }
    fun live() = Kit.ready(ctx) && brain.awake

    fun idle(w: Char, look: String) {
        who = w; exo.repeatMode = MediaPlayerApi.REPEAT_MODE_ONE; exo.volume = 0f
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(Reels.listening(ctx, o, w, look)))); exo.prepare(); exo.play()
    }

    /** Films an answer on the spot. False when this phone could not. */
    suspend fun sayLive(w: Char, look: String, text: String): Boolean = try {
        who = w; talk.say(w, look, text) { ms ->
            beat = Beat.LIVE; val parts = phrases(text); val all = parts.sumOf { it.length }.coerceAtLeast(1)
            scope.launch { for (p in parts) { caption = p; delay(ms * p.length / all) } }
        }
        Log.i("PTTEST", "live answer: $text"); true
    } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.i("PTTEST", "live failed", e); false } finally { talk.clear() }

    /** The viewer talks with a character until they fall silent. [filmed] are the ready-made reactions. */
    suspend fun converse(w: Char, mood: String, filmed: List<Original.Line>, film: suspend (List<Original.Line>) -> Unit) {
        val look = Reels.look(mood); var turn = 0
        while (true) {
            idle(w, look); caption = ""; more = turn > 0; beat = Beat.ASKING; sound.under(false)
            val a = CompletableDeferred<String?>().also { answer = it }
            val timer = if (turn > 0) scope.launch { var left = 80; while (left > 0) { delay(100); if (!busy && !paused) left-- }; a.complete(null) } else null
            if (route.say != null) scope.launch { delay(1500); if (turn == 0) a.complete(route.say) }
            val said = a.await(); timer?.cancel(); answer = null; busy = false
            if (said == null && turn > 0) break
            sound.under(true); if (said != null) remember("You", said) else remember("You", "(silence)")
            var done = false
            if (live() && said != null) {
                beat = Beat.THINKING
                val r = Lines.read(brain.ask(Lines.prompt(o, ep, w, mood, j, said, filmed)), said)
                if (r != null && sayLive(w, if (r.feeling == Original.Kind.WARM) "warm" else look, r.text)) {
                    remember(o.name(w), r.text); j = j.copy(trust = j.trust + when (r.feeling) { Original.Kind.WARM -> 1; Original.Kind.COLD -> -1; else -> 0 }); done = true
                }
            }
            if (!done) {
                val k = said?.let { Tone.of(it) } ?: Original.Kind.OTHER; Log.i("PTTEST", "answered '${said ?: ""}' -> $k")
                j = j.copy(trust = j.trust + when (k) { Original.Kind.WARM -> 1; Original.Kind.COLD -> -1; else -> 0 })
                filmed.firstOrNull { it.kind == k }?.let { film(listOf(it)) }
                break
            }
            turn++; if (turn >= 5 || route.say != null) break
        }
        more = false; Repo.put(j)
    }

    suspend fun film(part: List<Original.Line>) {
        exo.repeatMode = MediaPlayerApi.REPEAT_MODE_OFF; exo.volume = 1f; sound.under(true)
        exo.setMediaItems(part.map { MediaItem.fromUri(Uri.fromFile(Reels.line(ctx, o, it))) }); exo.prepare(); exo.play(); beat = Beat.FILM; var at = -1; var parts = emptyList<String>()
        while (exo.playbackState != MediaPlayerApi.STATE_ENDED) {
            val i = exo.currentMediaItemIndex
            if (i != at && i in part.indices) {
                at = i; val l = part[i]; line = l; if (l.who != 'N') who = l.who; parts = phrases(l.text)
                remember(if (l.who == 'N') "Narrator" else o.name(l.who), l.text)
                sound.score(when (Reels.look(l.mood)) { "warm" -> Mood.SOFT; "sad" -> Mood.SAD; "dark" -> Mood.TENSE; else -> if (ep.ending != null) Mood.SOFT else Mood.CALM }, j.path.size); sound.under(true)
            }
            val len = exo.duration; val pos = exo.currentPosition
            if (len > 700 && parts.isNotEmpty()) {
                val f = ((pos - 200f) / (len - 600)).coerceIn(0f, 1f) * parts.sumOf { it.length }; var s = 0; caption = parts.firstOrNull { s += it.length; f <= s } ?: parts.last()
            }
            if (cutIn) {
                cutIn = false; val item = exo.currentMediaItemIndex; val rest = part.drop(item)
                converse(who, "calm", emptyList()) { }
                exo.repeatMode = MediaPlayerApi.REPEAT_MODE_OFF; exo.volume = 1f; sound.under(true); beat = Beat.FILM
                exo.setMediaItems(rest.map { MediaItem.fromUri(Uri.fromFile(Reels.line(ctx, o, it))) }); exo.prepare(); exo.play()
                while (exo.playbackState != MediaPlayerApi.STATE_ENDED) { val k = exo.currentMediaItemIndex; rest.getOrNull(k)?.let { line = it; if (it.who != 'N') who = it.who; val ps = phrases(it.text); caption = ps[((exo.currentPosition.toFloat() / exo.duration.coerceAtLeast(1)) * ps.size).toInt().coerceIn(0, ps.lastIndex)] }; delay(50) }
                break
            }
            delay(50)
        }
    }

    fun choose(text: String, index: Int?) {
        val end = ep
        scope.launch {
            var i = index ?: Tone.closest(text, end.choices.map { it.first })
            j = j.say("You: $text"); val w = end.lines.last { it.who != 'N' }.who
            if (index == null && brain.awake) {
                beat = Beat.THINKING
                if (i == null) i = brain.ask(Lines.pick(o, end, text))?.let { Regex("[1-9]").find(it)?.value?.toInt()?.minus(1) }?.takeIf { it in end.choices.indices }
                if (live()) { idle(w, "calm"); val go = i ?: 0; Lines.read(brain.ask(Lines.bridge(o, end, w, j, text, end.choices[go].first)), text)?.let { r -> if (sayLive(w, "calm", r.text)) j = j.say("${o.name(w)}: ${r.text}") } }
            }
            // Words that fit neither way forward still count: a warm answer and a cold one lead to different places.
            val go = i ?: if (Tone.of(text) == Original.Kind.COLD) end.choices.lastIndex else 0
            Log.i("PTTEST", "original ${o.id} chose '${text.take(60)}' -> episode ${end.choices[go].second}")
            j = j.copy(path = j.path + end.choices[go].second); Repo.put(j); caption = ""; run++
        }
    }

    LaunchedEffect(run) {
        beat = Beat.LOADING; val e = o.episodes.getValue(j.now); sound.musicOn = Repo.state.value.settings.music
        if (!Reels.fetch(ctx, Reels.cast(o)) || !Reels.fetch(ctx, Reels.part(o, e.n))) { beat = Beat.FAILED; return@LaunchedEffect }
        // Both ways forward are fetched while this episode plays, so the choice never has to wait.
        scope.launch { e.choices.forEach { Reels.fetch(ctx, Reels.part(o, it.second)) } }
        if (brain.source == "none") brain.open(); if (live()) scope.launch { runCatching { talk.open() } }
        Log.i("PTTEST", "original ${o.id} episode ${e.n} mind=${brain.source} kit=${Kit.ready(ctx)}"); sound.play(R.raw.sfx_whoosh)
        var i = if (route.ask && run == 0) e.lines.indexOfFirst { it.kind == Original.Kind.ASK } else 0
        while (i < e.lines.size) {
            val stop = (i until e.lines.size).firstOrNull { e.lines[it].kind == Original.Kind.ASK } ?: e.lines.lastIndex
            film(e.lines.subList(i, stop + 1)); i = stop + 1; val ask = e.lines[stop]
            if (ask.kind == Original.Kind.ASK) { val r = e.lines.drop(i).takeWhile { it.kind.ordinal > Original.Kind.ASK.ordinal }; converse(ask.who, ask.mood, r) { film(it) }; i += r.size }
        }
        caption = ""; val w = e.lines.last { it.who != 'N' }
        if (e.ending != null) { j = j.copy(done = true); Repo.put(j); sound.play(R.raw.sfx_riser); beat = Beat.ENDED } else { idle(w.who, Reels.look(w.mood)); sound.under(false); sound.play(R.raw.sfx_choice); beat = Beat.CHOICE }
        Log.i("PTTEST", "original ${o.id} episode ${e.n} finished -> $beat")
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { if (beat == Beat.FILM) { if (it.x > size.width * .7f) { if (exo.hasNextMediaItem()) exo.seekToNextMediaItem() else exo.seekTo(exo.duration.coerceAtLeast(0)) } else paused = !paused } } }) {
        Stage(exo, talk)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x80000000), .15f to Color.Transparent, .55f to Color.Transparent, 1f to Color(0xD9000000))))
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.Filled.ArrowBack, "Leave the film", tint = Color.White) }
            Column(Modifier.weight(1f)) { Text(ep.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1); Text("${o.title}, chapter ${j.path.size}", color = Color(0xFFE4D8E2), fontSize = 13.sp, maxLines = 1) }
        }
        if (caption.isNotBlank() && (beat == Beat.FILM || beat == Beat.LIVE)) Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 104.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val told = beat == Beat.FILM && line?.who == 'N'; val shade = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 3f), 14f))
            if (!told) Text(o.name(who), color = Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, style = shade)
            Text(caption, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 29.sp, textAlign = TextAlign.Center, style = shade, fontFamily = if (told) Serif else null)
        }
        val bottom = Modifier.align(Alignment.BottomCenter)
        when (beat) {
            Beat.LOADING -> Box(Modifier.align(Alignment.Center)) { CircularProgressIndicator(color = Rouge) }
            Beat.FAILED -> Column(Modifier.align(Alignment.Center).padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("This chapter could not be downloaded. Check your connection.", color = Color.White, textAlign = TextAlign.Center); BigButton("Try again", Modifier.padding(top = 16.dp)) { run++ } }
            Beat.FILM -> if (live()) TextButton({ cutIn = true }, bottom.navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 22.dp).height(50.dp).clip(RoundedCornerShape(25.dp)).background(Color(0x55FFFFFF)).padding(horizontal = 12.dp)) { Text("Say something to ${o.name(who)}", color = Color.White, fontSize = 16.sp) }
            Beat.ASKING -> AnswerBar(o.name(who), more, null, emptyList(), bottom, { busy = it }, { sound.pause() }, { sound.resume() }) { t, _ -> answer?.complete(t) }
            Beat.THINKING -> Dots(bottom.navigationBarsPadding().padding(bottom = 60.dp))
            Beat.LIVE -> {}
            Beat.CHOICE -> AnswerBar(o.name(who), false, ep.question, ep.choices.map { it.first }, bottom, { busy = it }, { sound.pause() }, { sound.resume() }) { t, i -> if (t != null) choose(t, i) }
            Beat.ENDED -> Column(bottom.navigationBarsPadding().fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val all = o.episodes.values.mapNotNull { it.ending }; val got = st.endings["o${o.id}"].orEmpty()
                Text(ep.ending ?: "The End", style = MaterialTheme.typography.headlineMedium, color = Gold, textAlign = TextAlign.Center)
                Text("You have found ${got.size} of ${all.size} endings.", color = Color.White, textAlign = TextAlign.Center)
                BigButton("Play again and choose differently", Modifier.fillMaxWidth()) { j = Journey(o.id); Repo.put(j); run++ }
                TextButton(back) { Text("Back", color = Color.White) }
            }
        }
        if (paused && beat == Beat.FILM) Icon(Icons.Filled.PlayArrow, null, Modifier.align(Alignment.Center).size(84.dp), tint = Color(0xCCFFFFFF))
    }
}

/** The picture: filmed scenes from the player, and live answers drawn over them, both under the same film grain. */
@Composable
private fun Stage(exo: ExoPlayer, talk: Talk) {
    val grain = remember { android.graphics.Bitmap.createBitmap(IntArray(192 * 192) { val v = (Math.random() * 255).toInt(); (0x16 shl 24) or (v shl 16) or (v shl 8) or v }, 192, 192, android.graphics.Bitmap.Config.ARGB_8888) }
    val brush = remember { ShaderBrush(ImageShader(grain.asImageBitmap(), TileMode.Repeated, TileMode.Repeated)) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { while (true) { shift = Offset((Math.random() * 192).toFloat(), (Math.random() * 192).toFloat()); delay(83) } }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val ratio = 576f / 936f; val m = if (ratio > maxWidth / maxHeight) Modifier.fillMaxHeight().requiredWidth(maxHeight * ratio) else Modifier.fillMaxWidth().requiredHeight(maxWidth / ratio)
        AndroidView({ TextureView(it).also { v -> exo.setVideoTextureView(v) } }, m.align(Alignment.Center))
        val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
        Canvas(m.align(Alignment.Center)) {
            val p = talk.picture ?: return@Canvas; val k = size.width / p.frame.width
            drawIntoCanvas { c ->
                c.nativeCanvas.drawBitmap(p.frame, null, android.graphics.RectF(0f, 0f, size.width, size.height), paint)
                p.patch?.let { c.nativeCanvas.drawBitmap(it, null, android.graphics.RectF(p.box.left * k, p.box.top * k, p.box.right * k, p.box.bottom * k), paint) }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawContext.canvas.save(); drawContext.canvas.translate(-shift.x, -shift.y); drawRect(brush, Offset.Zero, androidx.compose.ui.geometry.Size(size.width + 192, size.height + 192)); drawContext.canvas.restore()
            drawRect(Brush.radialGradient(.55f to Color.Transparent, 1f to Color(0x66000000), center = center, radius = size.height * .62f))
        }
    }
}

@Composable
private fun Dots(modifier: Modifier) {
    val t by rememberInfiniteTransition(label = "dots").animateFloat(0f, 3f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "dots")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(9.dp)) { repeat(3) { i -> Box(Modifier.size(11.dp).clip(CircleShape).background(Color.White.copy(alpha = if (t.toInt() == i) 1f else .35f))) } }
}

/** Speak or type. The same bar is used to talk to a character and to decide what happens next. */
@Composable
private fun AnswerBar(name: String, more: Boolean, question: String?, choices: List<String>, modifier: Modifier, busy: (Boolean) -> Unit, hush: () -> Unit, unhush: () -> Unit, send: (String?, Int?) -> Unit) {
    val ctx = LocalContext.current; val ears = remember { Ears(ctx) }; var text by remember { mutableStateOf("") }; var hearing by remember { mutableStateOf(false) }; var note by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { ears.close(); if (hearing) unhush(); busy(false) } }
    fun listen() {
        hearing = true; busy(true); note = null; hush()
        ears.listen({ text = it }) { t -> hearing = false; unhush(); busy(false); if (t == null) note = "I did not catch that. Try again, or type it." else { text = ""; send(t, null) } }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else note = "Without the microphone you can still type." }
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .3f to Color(0xD90E0A12))).navigationBarsPadding().imePadding().padding(18.dp, 40.dp, 18.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(question ?: if (hearing) "$name is listening" else if (more) "Keep talking, or just watch" else "$name is waiting for your answer", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, color = Color.White, textAlign = if (question == null) TextAlign.Center else TextAlign.Start)
        note?.let { Text(it, color = Gold, fontSize = 14.sp) }
        if (!hearing) choices.forEachIndexed { i, c -> Text(c, Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xE633253C)).clickable { send(c, i) }.padding(16.dp, 13.dp), color = Color.White, fontSize = 16.sp) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(text, { text = it.take(300); busy(it.isNotBlank()) }, Modifier.weight(1f), readOnly = hearing, placeholder = { Text(if (question == null) "Say anything" else "Or say what you want to do") }, shape = RoundedCornerShape(26.dp), maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Panel, unfocusedContainerColor = Panel),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) send(text.trim(), null) }))
            val type = text.isNotBlank() && !hearing
            if (type || ears.able) FilledIconButton({
                when { type -> send(text.trim(), null); hearing -> ears.finish(); ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen(); else -> ask.launch(Manifest.permission.RECORD_AUDIO) }
            }, Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (hearing) Gold else Rouge)) { Icon(if (type) Icons.Filled.Send else if (hearing) Icons.Filled.Stop else Icons.Filled.Mic, if (type) "Send" else if (hearing) "Finish speaking" else "Speak", tint = if (hearing) Ink else Color.White) }
        }
        if (question == null && !hearing) TextButton({ send(null, null) }) { Text(if (more) "Continue the story" else "Say nothing", color = Color(0xFFE4D8E2)) }
    }
}

/** An original's own page. */
@Composable
fun OriginalScreen(id: String, go: (Route) -> Unit, back: () -> Unit) {
    val o = Repo.original(id) ?: return; val st by Repo.state.collectAsState(); val j = st.journeys[id]; val ctx = LocalContext.current
    val bmp = rememberBitmap("o$id") { Reels.poster(it, id) }; val ends = st.endings["o$id"].orEmpty(); val all = o.episodes.values.count { it.ending != null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 36.dp)) {
        Box(Modifier.fillMaxWidth().height(500.dp)) {
            bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x880E0A12), .3f to Color.Transparent, 1f to Ink)))
            IconButton(back, Modifier.statusBarsPadding().padding(8.dp)) { Icon(Icons.Filled.ArrowBack, "Back") }
            Column(Modifier.align(Alignment.BottomStart).padding(18.dp, 0.dp)) { Text(o.title, style = MaterialTheme.typography.headlineMedium); Text("${o.genre.label}, $all endings", color = Gold, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
        }
        Column(Modifier.padding(18.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(o.logline, fontSize = 16.sp, lineHeight = 23.sp)
            when {
                j == null || (j.path.size == 1 && j.said.isEmpty()) -> BigButton("Start the film", Modifier.fillMaxWidth()) { go(Route.Cinema(id)) }
                j.done -> BigButton("Play again and choose differently", Modifier.fillMaxWidth()) { Repo.put(Journey(id)); go(Route.Cinema(id)) }
                else -> { BigButton("Continue chapter ${j.path.size}", Modifier.fillMaxWidth()) { go(Route.Cinema(id)) }; OutlinedButton({ Repo.put(Journey(id)); go(Route.Cinema(id)) }, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Start over") } }
            }
            if (!Kit.ready(ctx)) KitCard()
            if (ends.isNotEmpty()) Text("Endings you have reached: ${ends.joinToString()}", color = Gold, fontSize = 14.sp)
            Text("Cast", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            o.cast.values.forEach { p -> Text(p.name, fontSize = 15.sp) }
            Note("You are ${o.you}.")
        }
    }
}

/** Offers the download that lets the cast answer live. */
@Composable
fun KitCard() {
    val ctx = LocalContext.current; val p by Kit.progress.collectAsState(); val e by Kit.error.collectAsState(); val ready = remember(p) { Kit.ready(ctx) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (ready) "Live conversation is ready" else "Talk with the cast for real", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Note(if (ready) "Characters answer your own words out loud, with their own voice and moving lips." else "Characters answer your own words out loud, with their own voice and moving lips. It is one free ${Kit.Piece.VOICE.mb + Kit.Piece.MOUTH.mb} MB download, and nothing you say leaves the phone for it.")
        e?.let { Text(it, color = Gold, fontSize = 14.sp) }
        if (p != null) { LinearProgressIndicator({ p ?: 0f }, Modifier.fillMaxWidth()); TextButton({ Kit.stop() }) { Text("Pause at ${((p ?: 0f) * 100).toInt()}%") } }
        else if (!ready) BigButton("Download") { Kit.start(ctx, listOf(Kit.Piece.VOICE, Kit.Piece.MOUTH)) }
    }
}
