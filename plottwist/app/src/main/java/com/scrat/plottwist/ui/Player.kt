package com.scrat.plottwist.ui

import android.util.Log
import android.view.TextureView
import androidx.compose.animation.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player as MediaPlayerApi
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.scrat.plottwist.R
import com.scrat.plottwist.Repo
import com.scrat.plottwist.data.*
import com.scrat.plottwist.media.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import kotlin.math.sin

/** What is on screen for one shot. */
private class Frame(val shot: Shot, val clip: File?, val still: ImageBitmap?, val zoom: Float, val index: Int, val live: Boolean = false)

private enum class Phase { LOADING, PLAYING, CHOICE, ENDED }

@Composable
fun PlayerScreen(route: Route.Player, back: () -> Unit) {
    val ctx = LocalContext.current
    val show = remember(route.id) { Repo.show(route.id) } ?: return
    val st by Repo.state.collectAsState()
    val scope = rememberCoroutineScope()
    var play by remember { mutableStateOf(Repo.playOrStart(show)) }
    var turn by remember { mutableIntStateOf(if (route.replay) 0 else play.turns.lastIndex) }
    var phase by remember { mutableStateOf(Phase.LOADING) }
    var status by remember { mutableStateOf("Opening the show") }
    var frame by remember { mutableStateOf<Frame?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var paused by remember { mutableStateOf(false) }
    var skip by remember { mutableIntStateOf(0) }
    var run by remember { mutableIntStateOf(0) }
    var skipToChoice by remember { mutableStateOf(route.atChoice) }
    var filming by remember { mutableStateOf<Job?>(null) }
    var typing by remember { mutableStateOf(false) }
    val sound = remember { Sound(ctx) }
    val voices = remember { Voices(ctx) }
    val exo = remember { ExoPlayer.Builder(ctx).build().apply { repeatMode = MediaPlayerApi.REPEAT_MODE_ONE; volume = 0f } }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false; exo.release(); sound.close(); voices.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { paused = true }
    LaunchedEffect(paused) { if (paused) { sound.pause(); exo.pause() } else { sound.resume(); exo.play() } }

    val episode = play.turns[turn.coerceIn(0, play.turns.lastIndex)].episode

    fun decide(text: String) {
        val t = text.trim(); if (t.isEmpty()) return
        typing = false; paused = false; note = null; phase = Phase.LOADING
        status = if (st.settings.key.isNotBlank() && st.settings.aiStory) "The AI is writing what happens next" else "Your choice is changing the story"
        scope.launch {
            val before = play
            val next = async { Repo.advance(show, t) }
            val willFilm = st.settings.film && System.currentTimeMillis() >= st.settings.filmAgain && Scene.filmable(t)
            // The new scene starts from a picture of the cast, so a first visit needs the show's pictures.
            val shoot = async { for (k in Packs.missing(ctx, show)) if (!Packs.ready(ctx, k)) Packs.fetch(ctx, k); Repo.film(show, before, t) }
            val (p, wrote) = next.await()
            if (willFilm) { status = "Filming your scene. This usually takes 10 to 60 seconds"; filming = shoot }
            shoot.join(); filming = null
            val n = wrote ?: if (shoot.isCancelled) null else shoot.await()
            Log.i("PTTEST", "typed '$t' -> episode ${p.current.n} ${p.current.title} ai=${p.current.byAi}")
            play = p; turn = p.turns.lastIndex; note = n; skipToChoice = false; run++
        }
    }

    LaunchedEffect(note, phase) { if (note != null && phase == Phase.PLAYING) { delay(7000); note = null } }

    LaunchedEffect(Unit) { route.typed?.let { decide(it) } }

    LaunchedEffect(run, turn) {
        if (route.typed != null && run == 0) return@LaunchedEffect
        phase = Phase.LOADING
        val s = Repo.state.value.settings
        sound.musicOn = s.music
        val zoomSeen = HashMap<String, Int>()
        val need = Packs.missing(ctx, show)
        if (need.isNotEmpty()) { status = "Loading the footage"; for (p in need) if (!Packs.fetch(ctx, p)) note = "Could not download this show's footage, so it plays with still pictures for now. Check your connection." }
        if (skipToChoice) {
            frame = heroFrame(ctx, show)
            phase = if (episode.ending != null) Phase.ENDED else Phase.CHOICE; return@LaunchedEffect
        }
        status = "Getting the cast on set"
        val lines = if (s.voices) voices.prepare(show, episode.shots, s.key.takeIf { it.isNotBlank() && s.aiVoices }) else episode.shots.map { CompletableDeferred<File?>(null) }
        Log.i("PTTEST", "episode ${episode.n} shots=${episode.shots.size} clips=${episode.shots.count { Packs.clip(ctx, show, it.visual, it.mood) != null }} voiced=${lines.count { it.isCompleted && it.await() != null }}")
        phase = Phase.PLAYING
        sound.play(R.raw.sfx_whoosh)
        // The viewer's own words come first, as a scene that was filmed for them.
        val said = play.turns.getOrNull(turn - 1)?.typed
        val scene = said?.let { Film.file(ctx, show, play.seed, episode.n - 1, it) }?.takeIf { it.exists() }
        val words = said?.let { Intents.read(it, show).spoken }
        if (scene != null) {
            val v = Scene.from(show, said)
            val still = withContext(Dispatchers.IO) { Packs.still(ctx, show, v)?.asImageBitmap() }
            val ms = withContext(Dispatchers.IO) { (Film.seconds(scene) * 1000).toLong() }
            frame = Frame(Shot(v, words?.let { show.hero.name }, words ?: "", Mood.TENSE), scene, still, 1f, -1, live = true)
            sound.score(Mood.TENSE, episode.n); if (s.voices) sound.under(true)
            Log.i("PTTEST", "playing the filmed scene, $ms ms")
            val mySkip = skip; var t = 0L
            while (t < ms + 250 && skip == mySkip) { delay(50); if (!paused) t += 50 }
            sound.under(false)
        }
        episode.shots.forEachIndexed { i, shot ->
            // Already said on camera in the filmed scene.
            if (scene != null && i == 0 && words != null && shot.speaker == show.hero.name) return@forEachIndexed
            val clip = Packs.clip(ctx, show, shot.visual, shot.mood)
            val times = zoomSeen.merge(clip?.path ?: shot.visual.name, 1, Int::plus)!!
            val still = withContext(Dispatchers.IO) { Packs.still(ctx, show, shot.visual)?.asImageBitmap() }
            // The same footage is reframed each time it returns, the way an editor punches in for coverage.
            val zoom = floatArrayOf(1f, 1.32f, 1.12f, 1.5f)[(times - 1) % 4]
            frame = Frame(shot, clip, still, zoom, i)
            sound.score(shot.mood, episode.n)
            if (shot.mood == Mood.HIT) sound.play(R.raw.sfx_hit, .6f)
            val mySkip = skip
            val job = launch {
                val f = lines[i].await()
                when {
                    f != null -> { sound.speak(f); delay(if (shot.mood == Mood.HIT) 380 else 220) }
                    else -> delay(900L + 62L * shot.line.length)
                }
            }
            val watcher = launch { snapshotFlow { skip }.first { it != mySkip }; job.cancel() }
            job.join(); watcher.cancel()
            snapshotFlow { paused }.first { !it }
        }
        if (route.replay && turn < play.turns.lastIndex) { turn++; return@LaunchedEffect }
        sound.play(if (episode.ending != null) R.raw.sfx_riser else R.raw.sfx_choice)
        // The decision belongs to the hero, so the camera ends on them.
        frame = heroFrame(ctx, show)
        phase = if (episode.ending != null) Phase.ENDED else Phase.CHOICE
        Log.i("PTTEST", "episode ${episode.n} finished -> $phase")
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTapGestures(onTap = { if (phase == Phase.PLAYING && !typing) { if (it.x > size.width * .7f) skip++ else paused = !paused } })
    }) {
        Picture(frame, exo, paused, st.settings.voices)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), .16f to Color.Transparent, .55f to Color.Transparent, 1f to Color(0xD9000000))))
        frame?.let { if (phase == Phase.PLAYING && it.shot.line.isNotBlank()) Subtitles(it, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 118.dp)) }

        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.Filled.ArrowBack, "Leave show", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(episode.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                Text("Episode ${episode.n} of ${show.seasonLength}", color = Color(0xFFE4D8E2), fontSize = 13.sp)
            }
            if (phase == Phase.PLAYING) IconButton({ paused = !paused }) { Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "Play" else "Pause", tint = Color.White) }
        }

        when (phase) {
            Phase.LOADING -> Column(Modifier.align(Alignment.Center).background(Color(0xB30E0A12), RoundedCornerShape(18.dp)).padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Rouge); Text(status, Modifier.padding(top = 14.dp), color = Color.White, textAlign = TextAlign.Center)
                filming?.let { job -> TextButton({ job.cancel() }, Modifier.padding(top = 6.dp)) { Text("Skip filming", color = Gold) } }
            }
            Phase.PLAYING -> if (!route.replay) {
                if (typing) DecisionPanel("Change the scene right now", emptyList(), Modifier.align(Alignment.BottomCenter), { typing = false; paused = false }) { decide(it) }
                else TextButton({ typing = true; paused = true }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp, 0.dp, 16.dp, 22.dp).fillMaxWidth().height(52.dp).background(Color(0x66FFFFFF), RoundedCornerShape(26.dp))) {
                    Text("Interrupt: say or do something", color = Color.White, fontSize = 16.sp)
                }
            }
            Phase.CHOICE -> DecisionPanel(episode.question, episode.choices, Modifier.align(Alignment.BottomCenter), null) { decide(it) }
            Phase.ENDED -> Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(episode.ending ?: "The End", style = MaterialTheme.typography.headlineMedium, color = Gold, textAlign = TextAlign.Center)
                Text("You earned this ending with your own choices.", color = Color.White, textAlign = TextAlign.Center)
                BigButton("Play again and choose differently", Modifier.fillMaxWidth()) { play = Repo.restart(show); turn = 0; skipToChoice = false; run++ }
                TextButton(back) { Text("Back to the show", color = Color.White) }
            }
        }
        if (paused && phase == Phase.PLAYING && !typing) Icon(Icons.Filled.PlayArrow, null, Modifier.align(Alignment.Center).size(84.dp), tint = Color(0xCCFFFFFF))
        note?.let { n ->
            Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp, 64.dp).background(Color(0xE61C1522), RoundedCornerShape(12.dp)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(n, Modifier.weight(1f, false).padding(vertical = 10.dp), color = Cream, fontSize = 14.sp); IconButton({ note = null }) { Icon(Icons.Filled.Close, "Dismiss", tint = Cream) }
            }
        }
    }
}

private suspend fun heroFrame(c: android.content.Context, show: Show): Frame {
    val still = withContext(Dispatchers.IO) { Packs.still(c, show, Visual.HERO)?.asImageBitmap() }
    return Frame(Shot(Visual.HERO, null, "", Mood.CALM), Packs.clip(c, show, Visual.HERO, Mood.CALM), still, 1f, 0)
}

@Composable
private fun DecisionPanel(question: String, choices: List<String>, modifier: Modifier, onClose: (() -> Unit)?, decide: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .14f to Color(0xE60E0A12))).navigationBarsPadding().imePadding().padding(18.dp, 40.dp, 18.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(question, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Color.White)
            onClose?.let { IconButton(it) { Icon(Icons.Filled.Close, "Keep watching", tint = Color.White) } }
        }
        choices.forEach { c ->
            Text(c, Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFF33253C)).clickable { decide(c) }.padding(16.dp, 13.dp), color = Color.White, fontSize = 16.sp)
        }
        OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth(), placeholder = { Text("Or type anything you want to happen") }, shape = RoundedCornerShape(14.dp), maxLines = 3,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Panel, unfocusedContainerColor = Panel),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { decide(text) }),
            trailingIcon = { IconButton({ decide(text) }, enabled = text.isNotBlank()) { Icon(Icons.Filled.Send, "Make it happen", tint = if (text.isBlank()) Dim else Rouge) } })
    }
}

private fun Modifier.clip(s: Shape) = graphicsLayer { shape = s; clip = true }

/** The camera: footage or a still, with a push-in, a shake on hits and a flash on the cut. */
@Composable
private fun Picture(f: Frame?, exo: ExoPlayer, paused: Boolean, voices: Boolean) {
    var ratio by remember { mutableFloatStateOf(.56f) }
    var shownClip by remember { mutableStateOf<String?>(null) }
    DisposableEffect(exo) {
        val l = object : MediaPlayerApi.Listener {
            override fun onVideoSizeChanged(v: VideoSize) { if (v.height > 0) ratio = v.width * v.pixelWidthHeightRatio / v.height }
            override fun onRenderedFirstFrame() { shownClip = exo.currentMediaItem?.mediaId }
        }
        exo.addListener(l); onDispose { exo.removeListener(l) }
    }
    LaunchedEffect(f) {
        val c = f?.clip ?: return@LaunchedEffect
        exo.volume = if (f.live && voices) 1f else 0f
        exo.repeatMode = if (f.live) MediaPlayerApi.REPEAT_MODE_OFF else MediaPlayerApi.REPEAT_MODE_ONE
        if (exo.currentMediaItem?.mediaId != c.path) { exo.setMediaItem(MediaItem.Builder().setMediaId(c.path).setUri(android.net.Uri.fromFile(c)).build()); exo.prepare() }
        if (!paused) exo.play()
    }
    val move = remember(f) { Animatable(0f) }
    val flash = remember(f) { Animatable(if (f?.shot?.mood == Mood.HIT) .75f else 0f) }
    LaunchedEffect(f, paused) { if (!paused) move.animateTo(1f, tween(9000, easing = LinearEasing)) }
    LaunchedEffect(f) { flash.animateTo(0f, tween(260)) }
    val shake = if (f?.shot?.mood == Mood.HIT) (1f - (move.value * 14f)).coerceAtLeast(0f) else 0f
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer {
        clip = true
        val z = if (f?.live == true) 1f else (f?.zoom ?: 1f) + .09f * move.value + shake * .04f
        scaleX = z; scaleY = z
        transformOrigin = TransformOrigin(.5f, .3f) // stay on the eyes
        translationX = sin(move.value * 900f) * shake * 22f; translationY = sin(move.value * 1300f) * shake * 14f
    }) {
        val box = maxWidth / maxHeight
        f?.still?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
        val show = f?.clip != null && shownClip == f.clip.path
        val m = if (ratio > box) Modifier.fillMaxHeight().requiredWidth(maxHeight * ratio) else Modifier.fillMaxWidth().requiredHeight(maxWidth / ratio)
        AndroidView({ TextureView(it).also { v -> v.isOpaque = false; exo.setVideoTextureView(v) } }, m.align(Alignment.Center).graphicsLayer { alpha = if (show) 1f else 0f })
    }
    if (f?.shot?.visual == Visual.CLUE) Box(Modifier.fillMaxSize().background(Brush.radialGradient(.35f to Color.Transparent, 1f to Color(0xCC000000))))
    if (flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
}

/** Short phrases, one after another, the way vertical dramas caption their lines. */
@Composable
private fun Subtitles(f: Frame, modifier: Modifier) {
    val parts = remember(f) { phrases(f.shot.line) }
    var i by remember(f) { mutableIntStateOf(0) }
    LaunchedEffect(f) { for (k in parts.indices) { i = k; delay(260L + parts[k].length * 58L) } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        f.shot.speaker?.let { Text(Names.short(it), color = Gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, style = outline()) }
        Text(parts[i.coerceAtMost(parts.lastIndex)], color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 25.sp, lineHeight = 31.sp, textAlign = TextAlign.Center, style = outline(), fontFamily = if (f.shot.speaker == null) Serif else null)
    }
}

private fun outline() = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 3f), 14f))

internal fun phrases(line: String): List<String> {
    val out = ArrayList<String>(); var cur = ""
    for (w in line.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        val next = if (cur.isEmpty()) w else "$cur $w"
        if (next.length > 38 && cur.isNotEmpty()) { out += cur; cur = w } else cur = next
        if (cur.last() in ".!?" && cur.length > 14) { out += cur; cur = "" }
    }
    if (cur.isNotEmpty()) if (out.isNotEmpty() && cur.length < 9) out[out.lastIndex] = out.last() + " " + cur else out += cur
    return out.ifEmpty { listOf(line) }
}
