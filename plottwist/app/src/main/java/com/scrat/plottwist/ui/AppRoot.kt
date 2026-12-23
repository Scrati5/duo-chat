package com.scrat.plottwist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.plottwist.Repo
import com.scrat.plottwist.data.*
import com.scrat.plottwist.media.Packs
import com.scrat.plottwist.media.Reels
import java.time.LocalDate

sealed interface Route {
    data class Tabs(val tab: Int) : Route
    data class Detail(val id: String) : Route
    data class Player(val id: String, val atChoice: Boolean = false, val typed: String? = null, val replay: Boolean = false) : Route
    data class Original(val id: String) : Route
    /** [ask] starts at the first question and [say] answers it, both for the self-test. */
    data class Cinema(val id: String, val ask: Boolean = false, val say: String? = null, val quick: Boolean = false, val decide: String? = null) : Route
    data class Editor(val id: String) : Route
}

@Composable
fun AppRoot(start: Route?) {
    var stack by remember { mutableStateOf(listOfNotNull(Route.Tabs(0), start)) }
    val go: (Route) -> Unit = { stack = stack + it }
    val back: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) }
    BackHandler(stack.size > 1, back)
    when (val r = stack.last()) {
        is Route.Tabs -> Tabs(r.tab, { stack = listOf(Route.Tabs(0)) + if (it == 0) emptyList() else listOf(Route.Tabs(it)) }, go)
        is Route.Detail -> DetailScreen(r.id, go, back)
        is Route.Player -> PlayerScreen(r, back)
        is Route.Original -> OriginalScreen(r.id, go, back)
        is Route.Cinema -> CinemaScreen(r, back)
        is Route.Editor -> EditorScreen(r.id, go, back)
    }
}

@Composable
private fun Tabs(tab: Int, onTab: (Int) -> Unit, go: (Route) -> Unit) {
    val items = listOf(Triple("Watch", Icons.Filled.PlayCircle, Icons.Outlined.PlayCircle), Triple("Create", Icons.Filled.Edit, Icons.Outlined.Edit), Triple("My shows", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary), Triple("Settings", Icons.Filled.Settings, Icons.Outlined.Settings))
    Scaffold(containerColor = Ink, bottomBar = {
        NavigationBar(containerColor = Panel) {
            items.forEachIndexed { i, (l, on, off) -> NavigationBarItem(tab == i, { onTab(i) }, { Icon(if (tab == i) on else off, null) }, label = { Text(l) }) }
        }
    }) { p ->
        Box(Modifier.padding(p).fillMaxSize()) {
            when (tab) { 0 -> HomeScreen(go); 1 -> CreateScreen(go); 2 -> LibraryScreen(go); else -> SettingsScreen() }
        }
    }
}

@Composable
private fun HomeScreen(go: (Route) -> Unit) {
    val st by Repo.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf<Genre?>(null) }
    val searching = query.isNotBlank() || genre != null
    Column {
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), placeholder = { Text("Search ${Repo.catalog.size} shows") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                trailingIcon = { if (searching) IconButton({ query = ""; genre = null }) { Icon(Icons.Filled.Close, "Clear search") } })
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Genre.entries) { g -> FilterChip(genre == g, { genre = if (genre == g) null else g }, { Text(g.label) }) }
        }
        if (searching) {
            val q = query.trim().lowercase()
            val hits = remember(q, genre) { Repo.catalog.filter { s -> (genre == null || s.genre == genre) && (q.isEmpty() || listOf(s.title, s.logline, s.hero.name, s.love.name, s.villain.name, s.genre.label).any { it.lowercase().contains(q) }) } }
            if (hits.isEmpty()) Note("No show matches \"$query\". You can write it yourself in Create.", Modifier.padding(24.dp))
            LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(hits, key = { it.id }) { s -> Poster(s) { go(Route.Detail(s.id)) } }
            }
            return@Column
        }
        val day = LocalDate.now().toEpochDay().toInt()
        val going = st.plays.values.filter { !it.finished }.sortedByDescending { it.updated }.mapNotNull { Repo.show(it.showId) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            val lead = Repo.originals[Math.floorMod(day, Repo.originals.size)]
            item { Hero("o${lead.id}", lead.title, lead.logline, { Reels.poster(it, lead.id) }) { go(Route.Original(lead.id)) } }
            item { Originals(Repo.originals) { go(Route.Original(it.id)) } }
            if (going.isNotEmpty()) item { Shelf("Continue watching", going) { go(Route.Player(it.id)) } }
            items(Genre.entries.let { g -> g.drop(day.mod(g.size)) + g.take(day.mod(g.size)) }) { g -> Shelf(g.label, remember(g) { Repo.catalog.filter { it.genre == g } }) { go(Route.Detail(it.id)) } }
        }
    }
}

@Composable
private fun Hero(key: String, title: String, logline: String, art: (android.content.Context) -> android.graphics.Bitmap?, open: () -> Unit) {
    val bmp = rememberBitmap(key, art)
    Box(Modifier.padding(16.dp, 12.dp).fillMaxWidth().height(400.dp).clip(RoundedCornerShape(18.dp)).background(PanelHigh).clickable(onClick = open)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.35f to Color.Transparent, 1f to Ink)))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Cream)
            Text(logline, Modifier.padding(top = 6.dp, bottom = 12.dp), color = Cream, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            BigButton("Play today's pick", onClick = open)
        }
    }
}

/** The films with a cast that looks at you and talks back. */
@Composable
private fun Originals(all: List<Original>, open: (Original) -> Unit) = Column(Modifier.padding(top = 8.dp)) {
    Text("Originals: talk with the cast", Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold, fontSize = 20.sp)
    LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(all, key = { it.id }) { o ->
            val bmp = rememberBitmap("o${o.id}") { Reels.poster(it, o.id) }
            Box(Modifier.width(176.dp).aspectRatio(.6f).clip(RoundedCornerShape(14.dp)).background(PanelHigh).clickable(onClickLabel = "Open ${o.title}") { open(o) }) {
                bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.5f to Color.Transparent, 1f to Color(0xF20E0A12))))
                Text(o.title, Modifier.align(Alignment.BottomStart).padding(12.dp), color = Cream, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
private fun Shelf(title: String, shows: List<Show>, open: (Show) -> Unit) = Column(Modifier.padding(top = 18.dp)) {
    Text(title, Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
    LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(shows, key = { it.id }) { s -> Poster(s, Modifier.width(122.dp)) { open(s) } }
    }
}

@Composable
private fun LibraryScreen(go: (Route) -> Unit) {
    val st by Repo.state.collectAsState()
    val liked = st.liked.mapNotNull { Repo.show(it) }
    val played = st.plays.values.sortedByDescending { it.updated }.mapNotNull { Repo.show(it.showId) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Text("My shows", Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp), style = MaterialTheme.typography.headlineMedium) }
        if (st.custom.isNotEmpty()) item { Shelf("Written by you", st.custom) { go(Route.Detail(it.id)) } }
        if (played.isNotEmpty()) item { Shelf("Watched", played) { go(Route.Detail(it.id)) } }
        if (liked.isNotEmpty()) item { Shelf("Saved", liked) { go(Route.Detail(it.id)) } }
        if (st.custom.isEmpty() && played.isEmpty() && liked.isEmpty()) item { Note("Shows you watch, save or write will be here.", Modifier.padding(16.dp)) }
    }
}

@Composable
private fun DetailScreen(id: String, go: (Route) -> Unit, back: () -> Unit) {
    val st by Repo.state.collectAsState()
    val s = Repo.show(id) ?: return
    val play = st.plays[id]
    val bmp = rememberBitmap(s.pack) { Packs.poster(it, s.pack) }
    val ends = st.endings[id].orEmpty()
    LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(460.dp)) {
                bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x880E0A12), .3f to Color.Transparent, 1f to Ink)))
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(back) { Icon(Icons.Filled.ArrowBack, "Back") }
                    IconButton({ Repo.like(id) }) { Icon(if (id in st.liked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (id in st.liked) "Remove from saved" else "Save") }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp, 0.dp)) {
                    Text(s.title, style = MaterialTheme.typography.headlineMedium)
                    Text("${s.genre.label}, ${s.seasonLength} episodes", color = Gold, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            Column(Modifier.padding(18.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(s.logline, fontSize = 16.sp, lineHeight = 23.sp)
                when {
                    play == null -> BigButton("Start episode 1", Modifier.fillMaxWidth()) { go(Route.Player(id)) }
                    play.finished -> {
                        BigButton("Watch my movie", Modifier.fillMaxWidth()) { go(Route.Player(id, replay = true)) }
                        OutlinedButton({ Repo.restart(s); go(Route.Player(id)) }, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Play again and choose differently") }
                    }
                    else -> {
                        BigButton("Continue episode ${play.current.n}", Modifier.fillMaxWidth()) { go(Route.Player(id)) }
                        OutlinedButton({ Repo.restart(s); go(Route.Player(id)) }, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Start over") }
                    }
                }
                if (s.custom) OutlinedButton({ go(Route.Editor(id)) }, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Edit this show") }
                if (ends.isNotEmpty()) Text("Endings you have reached: ${ends.joinToString()}", color = Gold, fontSize = 14.sp)
                Text("Cast", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Role.HERO to "You", Role.LOVE to "Love interest", Role.VILLAIN to "Villain").forEach { (r, l) ->
                        val f = rememberBitmap(s.face(r)) { c -> Packs.face(c, s.face(r)) }
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(.85f).clip(RoundedCornerShape(12.dp)).background(PanelHigh)) { f?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                            Text(s.person(r).name, Modifier.padding(top = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(l, color = Dim, fontSize = 13.sp)
                        }
                    }
                }
                if (play != null && play.turns.size > 1) {
                    Text("Your story so far", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
                    play.turns.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${t.episode.n}. ${t.episode.title}", fontSize = 15.sp)
                                t.typed?.let { Text("You: $it", color = Gold, fontSize = 14.sp) }
                            }
                            if (t.typed != null) TextButton({ Repo.rewind(s, t.episode.n); go(Route.Player(id, atChoice = true)) }) { Text("Change this") }
                        }
                    }
                }
            }
        }
    }
}
