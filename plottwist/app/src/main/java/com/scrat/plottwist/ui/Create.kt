package com.scrat.plottwist.ui

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.plottwist.Repo
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.ai.Writer
import com.scrat.plottwist.data.*
import com.scrat.plottwist.media.Packs
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun CreateScreen(go: (Route) -> Unit) {
    val st by Repo.state.collectAsState()
    val hasKey = st.settings.key.isNotBlank()
    var idea by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf(Genre.BIL) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun base() = Repo.catalog.filter { it.genre == genre }.random()
    fun open(s: Show) { Repo.saveShow(s); go(Route.Editor(s.id)) }

    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Write your own show", style = MaterialTheme.typography.headlineMedium) }
        item {
            OutlinedTextField(idea, { idea = it }, Modifier.fillMaxWidth(), label = { Text("Your idea") }, placeholder = { Text("A mechanic finds out that her new boss is the prince she left at the altar") }, minLines = 3, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Genre.entries) { g -> FilterChip(genre == g, { genre = g }, { Text(g.label) }) } } }
        if (hasKey) item {
            BigButton(if (busy) "Writing your show" else "Write it with AI", Modifier.fillMaxWidth(), enabled = !busy && idea.isNotBlank()) {
                busy = true; error = null
                scope.launch {
                    try {
                        val b = newShow(base(), idea)
                        val made = withContext(Dispatchers.IO) { Writer.parseShow(Gemini(st.settings.key).text(Writer.showPrompt(idea, genre), true), b) }
                        open(recast(made))
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "The AI could not write that one." } finally { busy = false }
                }
            }
        }
        item {
            val label = "Set it up myself"
            if (hasKey) OutlinedButton({ open(newShow(base(), idea)) }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(label) }
            else BigButton(label, Modifier.fillMaxWidth()) { open(newShow(base(), idea)) }
        }
        error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!hasKey) item { Note("Add a free Gemini key in Settings and the AI will write the whole show from your idea.") }
        item { TextButton({ importing = true }) { Text("Open a show someone sent you") } }
        if (st.custom.isNotEmpty()) item { Text("Your shows", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        items(st.custom, key = { it.id }) { s ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable { go(Route.Editor(s.id)) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                rememberBitmap(s.face(Role.HERO)) { Packs.face(it, s.face(Role.HERO)) }?.let { Image(it, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(s.title, fontWeight = FontWeight.Bold); Text(s.genre.label, color = Dim, fontSize = 14.sp) }
                IconButton({ go(Route.Detail(s.id)) }) { Icon(Icons.Filled.PlayArrow, "Open ${s.title}", tint = Rouge) }
            }
        }
    }
    if (importing) {
        var text by remember { mutableStateOf("") }; var bad by remember { mutableStateOf(false) }
        AlertDialog({ importing = false }, title = { Text("Open a shared show") }, text = {
            Column { OutlinedTextField(text, { text = it; bad = false }, Modifier.fillMaxWidth().heightIn(max = 220.dp), label = { Text("Paste the show here") }, isError = bad); if (bad) Text("That is not a complete Plot Twist show. Copy the whole message.", color = MaterialTheme.colorScheme.error) }
        }, confirmButton = { TextButton({
            runCatching { Codec.show(JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))) }.onSuccess { importing = false; open(it.copy(id = "c" + java.lang.Long.toString(System.nanoTime(), 36))) }.onFailure { bad = true }
        }) { Text("Open") } }, dismissButton = { TextButton({ importing = false }) { Text("Cancel") } })
    }
}

/** After the AI picks genders, make sure that the actors match them. */
private fun recast(s: Show): Show {
    fun fix(p: Person, r: Role): Person {
        val f = p.face!!; if (Repo.catalog.first { it.pack == f.pack }.person(f.role).gender == p.gender) return p
        val pick = Repo.catalog.filter { it.genre == s.genre }.shuffled().firstNotNullOf { c -> Role.entries.sortedBy { it != r }.firstOrNull { c.person(it).gender == p.gender }?.let { FaceRef(c.pack, it) } }
        return p.copy(face = pick)
    }
    return s.copy(hero = fix(s.hero, Role.HERO), love = fix(s.love, Role.LOVE), villain = fix(s.villain, Role.VILLAIN))
}

@Composable
fun EditorScreen(id: String, go: (Route) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val st by Repo.state.collectAsState()
    val saved = Repo.show(id) ?: return
    var s by remember(id) { mutableStateOf(saved) }
    var casting by remember { mutableStateOf<Role?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun save() { if (Repo.show(id) != null) Repo.saveShow(s) }
    DisposableEffect(id) { onDispose { save() } }

    Scaffold(containerColor = Ink, bottomBar = {
        Row(Modifier.background(Panel).navigationBarsPadding().imePadding().padding(14.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Play my show", Modifier.weight(1f)) { save(); go(Route.Player(id)) }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(18.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ save(); back() }) { Icon(Icons.Filled.ArrowBack, "Save and go back") }
                    Text("Your show", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton({ save(); ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Open this in Plot Twist, under Create:\n" + Codec.show(s)), "Share show")) }) { Icon(Icons.Filled.Share, "Share show") }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete show") }
                }
            }
            item { Field("Title", s.title) { s = s.copy(title = it) } }
            item { Field("What is it about?", s.logline, 2) { s = s.copy(logline = it) } }
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Genre.entries) { g -> FilterChip(s.genre == g, { s = s.copy(genre = g) }, { Text(g.label) }) } } }
            item { Heading("Cast") }
            items(listOf(Role.HERO to "Hero (the one you play)", Role.LOVE to "Love interest", Role.VILLAIN to "Villain")) { (r, l) ->
                val p = s.person(r)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val f = rememberBitmap(s.face(r)) { Packs.face(it, s.face(r)) }
                    Box(Modifier.size(84.dp, 104.dp).clip(RoundedCornerShape(12.dp)).background(PanelHigh).clickable(onClickLabel = "Choose an actor") { casting = r }, contentAlignment = Alignment.BottomCenter) {
                        f?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Text("Change", Modifier.fillMaxWidth().background(Ink.copy(alpha = .75f)).padding(3.dp), fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    Box(Modifier.padding(start = 12.dp)) { Field(l, p.name) { n -> val q = p.copy(name = n); s = when (r) { Role.HERO -> s.copy(hero = q); Role.LOVE -> s.copy(love = q); Role.VILLAIN -> s.copy(villain = q) } } }
                }
            }
            item { Heading("Plot") }
            item { Field("Main location", s.placeA) { s = s.copy(placeA = it) } }
            item { Field("Second location", s.placeB) { s = s.copy(placeB = it) } }
            item { Field("The villain plans to...", s.scheme, 2) { s = s.copy(scheme = it) } }
            item { Field("A mysterious object", s.clue) { s = s.copy(clue = it) } }
            item { Field("The secret that comes out", s.secret, 2) { s = s.copy(secret = it) } }
            item { Field("The final twist", s.twist, 2) { s = s.copy(twist = it) } }
            item {
                Text("Season length: ${s.seasonLength} episodes"); Slider(s.seasonLength.toFloat(), { s = s.copy(seasonLength = it.toInt()) }, valueRange = 3f..30f)
            }
            item { Heading("Script") }
            item { Note("Leave this empty and the story is written as you play. Or write the episodes yourself: * for narration, NAME: for dialogue, ? for the question, and > for each choice with the episode it leads to.") }
            if (st.settings.key.isNotBlank()) item {
                OutlinedButton({
                    busy = true; error = null
                    scope.launch { try { val t = withContext(Dispatchers.IO) { Gemini(st.settings.key).text(Writer.scriptPrompt(s, 6), false) }; s = s.copy(script = t.replace("```", "").trim()) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message } finally { busy = false } }
                }, enabled = !busy) { Text(if (busy) "Writing six episodes" else if (s.script.isBlank()) "Draft the script with AI" else "Replace with a new AI draft") }
            }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (s.script.isBlank()) item { OutlinedButton({ s = s.copy(script = scriptTemplate(s)) }) { Text("Start from an example") } }
            item {
                OutlinedTextField(s.script, { s = s.copy(script = it) }, Modifier.fillMaxWidth(), label = { Text("Episodes") }, minLines = 6, textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 21.sp), shape = RoundedCornerShape(14.dp))
            }
            if (s.script.isNotBlank()) item {
                val eps = remember(s) { Script.parse(s.script, s) }; val iss = remember(s) { Script.issues(s.script, s) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Note("${eps.size} episodes, ${eps.sumOf { it.shots.size }} shots. After the last one, the story keeps going by itself unless you add END: and a name for the ending.")
                    iss.take(5).forEach { Text((if (it.line > 0) "Line ${it.line}: " else "") + it.message, color = Gold, fontSize = 14.sp) }
                }
            }
        }
    }
    casting?.let { r -> CastPicker(s.person(r).gender, { casting = null }) { face, g, look ->
        val q = s.person(r).copy(face = face, gender = g, look = look)
        s = when (r) { Role.HERO -> s.copy(hero = q, pack = face.pack); Role.LOVE -> s.copy(love = q); Role.VILLAIN -> s.copy(villain = q) }; casting = null
    } }
    if (confirmDelete) AlertDialog({ confirmDelete = false }, title = { Text("Delete ${s.title}?") }, text = { Text("The show and your progress in it are removed from this phone.") }, confirmButton = { TextButton({ Repo.deleteShow(id); back() }) { Text("Delete") } }, dismissButton = { TextButton({ confirmDelete = false }) { Text("Keep it") } })
}

@Composable private fun Heading(t: String) = Text(t, Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)

@Composable private fun Field(label: String, value: String, lines: Int = 1, on: (String) -> Unit) =
    OutlinedTextField(value, on, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines, singleLine = lines == 1, shape = RoundedCornerShape(12.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CastPicker(start: Char, close: () -> Unit, pick: (FaceRef, Char, String) -> Unit) {
    var g by remember { mutableStateOf(start) }
    val all = remember(g) { Repo.catalog.flatMap { s -> Role.entries.filter { s.person(it).gender == g }.map { Triple(FaceRef(s.pack, it), s.genre, s.person(it).look) } } }
    ModalBottomSheet(close, containerColor = Panel, sheetState = rememberModalBottomSheetState(true)) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(g == 'f', { g = 'f' }, { Text("Women") }); FilterChip(g == 'm', { g = 'm' }, { Text("Men") }) }
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxHeight(.85f), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(all, key = { "${it.first.pack}${it.first.role}" }) { (f, genre, look) ->
                val b = rememberBitmap(f) { Packs.face(it, f) }
                Box(Modifier.aspectRatio(.82f).clip(RoundedCornerShape(10.dp)).background(PanelHigh).clickable(onClickLabel = "Cast this actor") { pick(f, g, look) }) { b?.let { Image(it, "$look, ${genre.label}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
        }
    }
}
