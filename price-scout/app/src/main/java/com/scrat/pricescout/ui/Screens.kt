@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.scrat.pricescout.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.pricescout.Analysis
import com.scrat.pricescout.Confidence
import com.scrat.pricescout.FakeSale
import com.scrat.pricescout.Matching
import com.scrat.pricescout.NetImage
import com.scrat.pricescout.Offer
import com.scrat.pricescout.Prefs
import com.scrat.pricescout.Query
import com.scrat.pricescout.Verdict
import com.scrat.pricescout.WatchWorker
import com.scrat.pricescout.sources.Charts
import com.scrat.pricescout.sources.StoreLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Bg = Color(0xFF0F1115)
val Card = Color(0xFF181B22)
val Card2 = Color(0xFF20242D)
val Accent = Color(0xFF4ADE80)
val Dim = Color(0xFF9AA3B2)
val Bad = Color(0xFFF87171)
val Warn = Color(0xFFFBBF24)

fun verdictColor(v: Verdict) = when (v) {
    Verdict.GREAT -> Accent
    Verdict.REAL_SALE -> Color(0xFF60A5FA)
    Verdict.FAIR -> Dim
    Verdict.SUSPICIOUS -> Warn
    Verdict.FAKE -> Bad
    Verdict.CHEAPER_ELSEWHERE -> Color(0xFFFB923C)
    Verdict.UNKNOWN -> Color(0xFF6B7280)
}

fun money(v: Double) = FakeSale.money(v)

@Composable
fun PriceScoutTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Color(0xFF06260F), background = Bg, surface = Bg, surfaceVariant = Card), content = content)
}

@Composable
fun AppRoot(s: AppState, onScan: () -> Unit, onPhoto: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Bg) {
        // targetSdk 35 draws edge-to-edge: keep content below the status bar / camera cutout.
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)))) {
            Box(Modifier.weight(1f)) {
                when {
                    s.detail != null -> DetailScreen(s, s.detail!!)
                    s.tab == Tab.SEARCH -> SearchScreen(s, onScan, onPhoto)
                    s.tab == Tab.WATCH -> WatchScreen(s)
                    else -> SettingsScreen(s)
                }
            }
            NavigationBar(containerColor = Card) {
                NavigationBarItem(s.tab == Tab.SEARCH && s.detail == null, { s.detail = null; s.tab = Tab.SEARCH }, { Icon(Icons.Default.Search, null) }, label = { Text("Compare") })
                NavigationBarItem(s.tab == Tab.WATCH && s.detail == null, { s.detail = null; s.tab = Tab.WATCH }, { Icon(Icons.Default.Bookmark, null) }, label = { Text("Watching") })
                NavigationBarItem(s.tab == Tab.SETTINGS && s.detail == null, { s.detail = null; s.tab = Tab.SETTINGS }, { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ search
@Composable
fun SearchScreen(s: AppState, onScan: () -> Unit, onPhoto: () -> Unit) {
    val ctx = LocalContext.current
    val q = s.query
    val good = s.offers.filter { it.match >= Matching.SAME }
    val maybe = s.offers.filter { it.match >= Matching.MAYBE && it.match < Matching.SAME }
    var showMaybe by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Price Scout", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Is it cheaper elsewhere in Canada? Is the sale real?", color = Dim, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = s.input, onValueChange = { s.input = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Product name, model or barcode") },
                trailingIcon = { IconButton({ if (s.input.isNotBlank()) s.runQuery(Query(s.input.trim())) }) { Icon(Icons.Default.Search, "Search") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (s.input.isNotBlank()) s.runQuery(Query(s.input.trim())) }),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onScan, Modifier.weight(1f)) { Icon(Icons.Default.QrCodeScanner, null); Spacer(Modifier.width(6.dp)); Text("Scan barcode") }
                OutlinedButton(onPhoto, Modifier.weight(1f)) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Photo / tag") }
            }
            if (s.status.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(s.status, color = Warn, fontSize = 13.sp) }
        }
        if (q == null) {
            item {
                if (!remember(s.tab) { overlayEnabled(ctx) }) Text("The floating \$ bubble is off. Settings → Shopping bubble shows how to turn it on.",
                    color = Warn, fontSize = 13.sp, modifier = Modifier.clickable { s.tab = Tab.SETTINGS })
            }
            item { HowItWorks() }
            return@LazyColumn
        }
        item { SourceStrip(s) }
        q.shared?.let { sh ->
            item { Text("The item you shared", color = Dim, fontSize = 13.sp) }
            item { OfferCard(s, s.offers.firstOrNull { it.key == sh.key } ?: sh, highlight = true) }
        }
        if (good.isNotEmpty() && Matching.tooBroad(good)) item {
            Text("These look like different products (prices range ${money(good.minOf { it.price })} – ${money(good.maxOf { it.price })}). Add the model number for a real comparison.", color = Warn, fontSize = 13.sp)
        }
        if (good.isNotEmpty()) item { BestSummary(s, good) }
        if (good.isEmpty() && !s.busy) item {
            Text("No exact matches found. Try the model number (e.g. \"WH-1000XM5\") or scan the barcode.", color = Dim)
        }
        items(good.filter { it.key != q.shared?.key }, key = { "g" + it.key }) { OfferCard(s, it) }
        if (maybe.isNotEmpty()) item {
            TextButton({ showMaybe = !showMaybe }) { Text((if (showMaybe) "Hide " else "Show ") + "${maybe.size} possibly different items (accessories, other models)") }
        }
        if (showMaybe) items(maybe, key = { "m" + it.key }) { OfferCard(s, it) }
        item {
            Spacer(Modifier.height(6.dp))
            Text("Check other stores yourself", color = Dim, fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StoreLinks.all.forEach { (name, base) ->
                    Pill(name, Card2, Color.White) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(base + Uri.encode(q.text)))) }
                }
            }
        }
    }
}

@Composable
fun HowItWorks() {
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Ways to check an item", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("• Type a name or model number above", color = Dim)
        Text("• Scan the barcode on the box or shelf", color = Dim)
        Text("• Snap the product or its shelf tag: Gemini reads the name and the store's price", color = Dim)
        Text("• In Amazon, Walmart, Best Buy or a browser tap Share → Price Scout", color = Dim)
        Text("• Or turn on the floating \$ bubble (Settings → Shopping bubble) and tap it on any product page", color = Dim)
        Spacer(Modifier.height(4.dp))
        Text("Fake-sale check: a \"was\" price counts only if the item actually sold at it for most of the last 6 months. " +
            "Amazon history comes from Keepa / camelcamelcamel charts; other stores build history as you search and watch items.", color = Dim, fontSize = 13.sp)
    }
}

@Composable
fun SourceStrip(s: AppState) {
    val names = s.engine.sources().associate { it.id to it.label }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (s.running.toList() + s.results.keys).distinct().forEach { id ->
            val r = s.results[id]
            val label = names[id] ?: id
            when {
                r == null -> Row(Modifier.background(Card2, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)); Text(label, fontSize = 12.sp, color = Dim)
                }
                r.error != null -> Pill("$label: ${r.error}", Color(0xFF3A1F22), Bad)
                else -> Pill("$label: ${r.offers.count { it.match >= Matching.SAME }}", Card2, if (r.offers.any { it.match >= Matching.SAME }) Accent else Dim)
            }
        }
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, onClick: (() -> Unit)? = null) {
    Text(text, color = fg, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.background(bg, RoundedCornerShape(50)).let { if (onClick != null) it.clickable { onClick() } else it }.padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
fun BestSummary(s: AppState, good: List<Offer>) {
    val solid = good.filter { it.confidence != Confidence.AI }
    val best = (solid.ifEmpty { good }).minBy { it.price }
    val high = good.maxOf { it.price }
    val watched = remember(s.watchRev, s.query) { s.query?.let { s.engine.db.isWatched(it.text) } ?: false }
    Column(Modifier.fillMaxWidth().background(Color(0xFF13351F), RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text("Lowest price found", color = Accent, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(money(best.price), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text("at ${best.store}", color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (good.size > 1) Text("${good.size} matching listings, ${money(best.price)} – ${money(high)}. Save ${money(high - best.price)} vs. the most expensive.", color = Dim, fontSize = 13.sp)
        if (best.confidence != Confidence.LIVE) Text(if (best.confidence == Confidence.FLYER) "Flyer price: check dates and conditions." else "From AI web search: confirm on the store page.", color = Warn, fontSize = 12.sp)
        if (s.busy) Text("Still checking stores…", color = Dim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ s.detail = best }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Details") }
            OutlinedButton({ s.toggleWatch() }) {
                Icon(if (watched) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, null); Spacer(Modifier.width(6.dp))
                Text(if (watched) "Watching" else "Watch price")
            }
        }
    }
}

@Composable
fun OfferCard(s: AppState, o: Offer, highlight: Boolean = false) {
    val a: Analysis? = s.analyses[o.key]
    Row(
        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(12.dp))
            .let { if (highlight) it.border(1.dp, Accent, RoundedCornerShape(12.dp)) else it }
            .clickable { s.detail = o }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetImage(o.imageUrl, Modifier.size(64.dp).background(Color.White, RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(o.store, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(o.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (o.note.isNotBlank()) Text(o.note, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (a != null) Spacer(Modifier.height(3.dp))
            if (a != null) Pill(a.verdict.label, verdictColor(a.verdict).copy(alpha = 0.18f), verdictColor(a.verdict))
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(o.price), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            o.wasPrice?.let { Text(money(it), color = Dim, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough) }
            o.discountPct?.let { Text("-$it%", color = Warn, fontSize = 12.sp) }
        }
    }
}

// ------------------------------------------------------------------------------------------ detail
@Composable
fun DetailScreen(s: AppState, o: Offer) {
    val ctx = LocalContext.current
    val a = s.analyses[o.key]
    val hist = remember(o.key, s.offers) { s.engine.db.history(o.key) }
    val asin = if (o.source == "amazon") o.listingId else ""
    LaunchedEffect(asin) { if (asin.isNotBlank()) s.loadChart(asin) }
    val chart = if (asin.isNotBlank()) s.charts[asin] else null
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ s.detail = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(o.store, color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        }
        if (o.imageUrl.isNotBlank()) NetImage(o.imageUrl, Modifier.fillMaxWidth().height(200.dp).background(Color.White, RoundedCornerShape(12.dp)))
        Text(o.title, color = Color.White, fontSize = 17.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(money(o.price), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            o.wasPrice?.let { Spacer(Modifier.width(8.dp)); Text("was " + money(it), color = Dim, textDecoration = TextDecoration.LineThrough, modifier = Modifier.padding(bottom = 4.dp)) }
            o.discountPct?.let { Spacer(Modifier.width(8.dp)); Text("-$it%", color = Warn, modifier = Modifier.padding(bottom = 4.dp)) }
        }
        if (o.note.isNotBlank()) Text(o.note, color = Dim, fontSize = 13.sp)
        if (a != null) {
            Column(Modifier.fillMaxWidth().background(verdictColor(a.verdict).copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                Text(a.verdict.label, color = verdictColor(a.verdict), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                a.reasons.forEach { Text("• $it", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                if (a.verdict == Verdict.UNKNOWN) Text("No history yet for this listing. Tap Watch on the results page and Price Scout will check it twice a day.", color = Dim, fontSize = 13.sp)
            }
        }
        if (asin.isNotBlank()) {
            Text("Amazon chart, 1 year (Keepa / camelcamelcamel)", color = Dim, fontSize = 13.sp)
            val png = chart?.first
            when {
                asin in s.chartLoading -> CircularProgressIndicator()
                png != null -> {
                    val bmp = remember(png) { com.scrat.pricescout.Images.decode(png, 1200) }
                    if (bmp != null) Image(bmp.asImageBitmap(), "Price history", Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)), contentScale = ContentScale.FillWidth)
                }
                else -> Text("Chart not available right now.", color = Dim)
            }
            chart?.second?.let { st ->
                Text(listOfNotNull(st.lowest?.let { "Lowest ${money(it)}" }, st.typical90?.let { "Typical (90 d) ${money(it)}" }, st.highest?.let { "Highest ${money(it)}" }).joinToString("  ·  ") + "  (read by Gemini)", color = Color.White, fontSize = 13.sp)
            }
            if (chart?.second == null && s.prefs.geminiKey.isBlank()) Text("Add a Gemini key in Settings and the app reads this chart for the fake-sale check.", color = Dim, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://keepa.com/#!product/6-$asin"))) }) { Text("Keepa") }
                OutlinedButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ca.camelcamelcamel.com/product/$asin"))) }) { Text("camelcamelcamel") }
            }
        }
        val now = remember { System.currentTimeMillis() }
        val series = remember(hist, chart?.second) { com.scrat.pricescout.History.series(hist, chart?.second, 90, now) }
        Text("Price history · last 3 months", color = Color.White, fontWeight = FontWeight.SemiBold)
        if (series.size >= 2) {
            HistoryChart(series, now - 90 * com.scrat.pricescout.History.DAY, now)
            Text(if (chart?.second != null) "From the Amazon price chart plus prices this app has seen." else "From prices this app has seen for this listing.", color = Dim, fontSize = 12.sp)
        } else if (asin.isNotBlank() && s.prefs.geminiKey.isBlank()) {
            Text("Add a Gemini key in Settings to turn Amazon's chart below into this graph.", color = Dim, fontSize = 13.sp)
        } else if (asin.isNotBlank() && asin in s.chartLoading) {
            Text("Reading Amazon's price chart…", color = Dim, fontSize = 13.sp)
        } else Text(
            (if (hist.size == 1) "First seen ${money(hist[0].price)}. " else "") +
                "This store doesn't publish history, so it builds as Price Scout sees the item. Tap Watch on the results page and it's checked twice a day.",
            color = Dim, fontSize = 13.sp)
        if (o.url.isNotBlank()) Button({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(o.url))) }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Spacer(Modifier.width(6.dp)); Text("Open at ${o.store}")
        }
        // Others for comparison
        val others = s.offers.filter { it.match >= Matching.SAME && it.key != o.key }.take(8)
        if (others.isNotEmpty()) {
            HorizontalDivider(color = Card2)
            Text("Elsewhere", color = Dim, fontSize = 13.sp)
            others.forEach { OfferCard(s, it) }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun HistoryChart(points: List<com.scrat.pricescout.PricePoint>, from: Long, to: Long) {
    val sum = com.scrat.pricescout.History.summary(points, to)
    var lo = points.minOf { it.price }; var hi = points.maxOf { it.price }
    if (hi - lo < 1) { lo -= 1; hi += 1 }
    val pad = (hi - lo) * 0.12
    val yLo = lo - pad; val yHi = hi + pad
    val df = remember { java.text.SimpleDateFormat("MMM d", java.util.Locale.CANADA) }
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Row {
            Column(Modifier.height(160.dp).padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(money(hi).substringBefore('.'), color = Dim, fontSize = 11.sp)
                Text(money((hi + lo) / 2).substringBefore('.'), color = Dim, fontSize = 11.sp)
                Text(money(lo).substringBefore('.'), color = Dim, fontSize = 11.sp)
            }
            Canvas(Modifier.weight(1f).height(160.dp)) {
                fun x(t: Long) = ((t - from).toFloat() / (to - from).coerceAtLeast(1)) * size.width
                fun y(p: Double) = (size.height - ((p - yLo) / (yHi - yLo)) * size.height).toFloat()
                for (v in listOf(hi, (hi + lo) / 2, lo)) drawLine(Color(0x33FFFFFF), Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 2f,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
                val path = Path()
                points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.ts), y(p.price)) else { path.lineTo(x(p.ts), y(points[i - 1].price)); path.lineTo(x(p.ts), y(p.price)) } }
                path.lineTo(size.width, y(points.last().price))
                val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(x(points.first().ts), size.height); close() }
                drawPath(area, Accent.copy(alpha = 0.18f))
                drawPath(path, Accent, style = Stroke(width = 5f))
                drawCircle(Accent, 9f, Offset(size.width, y(points.last().price)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 40.dp)) {
            Text(df.format(java.util.Date(from)), color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(df.format(java.util.Date((from + to) / 2)), color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(df.format(java.util.Date(to)), color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        if (sum != null) {
            Spacer(Modifier.height(6.dp))
            Text("Now ${money(sum.current)} · usually ${money(sum.typical)} · low ${money(sum.low)} · high ${money(sum.high)}", color = Color.White, fontSize = 13.sp)
        }
    }
}

// ------------------------------------------------------------------------------------------ watchlist
@Composable
fun WatchScreen(s: AppState) {
    val scope = rememberCoroutineScope()
    var rev by remember { mutableStateOf(0) }
    val list = remember(s.watchRev, rev) { s.engine.db.watches() }
    val df = remember { java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.CANADA) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Watching", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Checked about every 12 hours. You get a notification when the best price drops 3% or more, or hits your target. Each check also adds to the item's price history.", color = Dim, fontSize = 13.sp)
        }
        if (list.isEmpty()) item { Text("Nothing yet. Search an item and tap Watch price.", color = Dim) }
        items(list, key = { it.id }) { w ->
            var target by remember(w.id) { mutableStateOf(w.target?.let { "%.2f".format(it) } ?: "") }
            Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { s.runQuery(Query(w.q, upc = w.upc, asin = w.asin)) }) {
                        Text(w.q, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(w.best?.let { "Best ${money(it)} at ${w.bestStore}" } ?: "No price yet", color = Accent, fontSize = 13.sp)
                        Text("Checked ${df.format(java.util.Date(w.checked))}", color = Dim, fontSize = 11.sp)
                    }
                    IconButton({ s.engine.db.removeWatch(w.q); rev++ }) { Icon(Icons.Default.Delete, "Remove", tint = Dim) }
                }
                OutlinedTextField(target, { v ->
                    target = v
                    s.engine.db.setTarget(w.id, v.replace(',', '.').toDoubleOrNull())
                }, label = { Text("Alert me at or below ($)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        }
        if (list.isNotEmpty()) item {
            val ctx = LocalContext.current
            OutlinedButton({
                androidx.work.WorkManager.getInstance(ctx).enqueue(androidx.work.OneTimeWorkRequestBuilder<WatchWorker>().build())
                s.status = "Checking watched items in the background…"
                scope.launch { kotlinx.coroutines.delay(60_000); rev++ }
            }) { Text("Check all now") }
        }
    }
}

// ------------------------------------------------------------------------------------------ settings
@Composable
fun SettingsScreen(s: AppState) {
    val p = s.prefs
    var keyText by remember { mutableStateOf(p.geminiKey) }
    var postal by remember { mutableStateOf(p.postalCode) }
    var model by remember { mutableStateOf(p.geminiModel) }
    var ai by remember { mutableStateOf(p.aiSearch) }
    var charts by remember { mutableStateOf(p.aiReadCharts) }
    var rev by remember { mutableStateOf(0) }
    var test by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)

        Text("Gemini (free key from aistudio.google.com)", color = Accent, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(keyText, { keyText = it; p.geminiKey = it }, label = { Text("Gemini API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Text("Used for: photo/shelf-tag recognition, reading Amazon price charts, and the AI web search of stores without a free feed. Today: " +
            "${p.geminiToday("text") + p.geminiToday("chart")} calls, ${p.geminiToday("search")} search calls.", color = Dim, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Prefs.MODELS.forEach { m -> Pill(m + if (m == model) " ✓" else "", if (m == model) Color(0xFF13351F) else Card2, if (m == model) Accent else Dim) { model = m; p.geminiModel = m } }
        }
        Text("Flash-Lite has the bigger free daily allowance; Flash reads photos and charts a bit better.", color = Dim, fontSize = 12.sp)
        OutlinedButton({
            test = "Testing…"
            scope.launch {
                test = try {
                    withContext(Dispatchers.IO) {
                        val g = com.scrat.pricescout.Gemini(p)
                        g.generate(org.json.JSONArray().put(g.textPart("Reply with the single word OK")), json = false).first.trim().take(40)
                    }.let { "Key works: $it" }
                } catch (e: Exception) { "Failed: ${e.message}" }
            }
        }) { Text("Test key") }
        if (test.isNotBlank()) Text(test, color = if (test.startsWith("Key works")) Accent else Warn, fontSize = 13.sp)
        ToggleRow("AI web search of other stores", "Gemini + Google Search for Costco, Canadian Tire, Home Depot, Staples, etc. Results are marked \"AI\" and can be wrong: open the link before you buy.", ai) { ai = it; p.aiSearch = it }
        ToggleRow("Read Amazon price charts with Gemini", "Turns the Keepa / camel chart into numbers for the fake-sale check (one call per item per day).", charts) { charts = it; p.aiReadCharts = it }

        HorizontalDivider(color = Card2)
        OverlaySettings(s)

        HorizontalDivider(color = Card2)
        Text("Flyers", color = Accent, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(postal, { postal = it; p.postalCode = it }, label = { Text("Postal code (for local flyers)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        HorizontalDivider(color = Card2)
        Text("Stores", color = Accent, fontWeight = FontWeight.SemiBold)
        key(rev) {
            s.engine.sources().filter { it.id != "gemini" }.forEach { src ->
                ToggleRow(src.label, src.blurb, p.sourceOn(src.id)) { p.setSource(src.id, it); rev++ }
            }
        }
        HorizontalDivider(color = Card2)
        Text("Limits worth knowing", color = Accent, fontWeight = FontWeight.SemiBold)
        Text(
            "• No Canadian store offers a free price API. This app reads the same pages and feeds their websites use, from your phone. If a store changes its site, that store shows an error until the app is updated.\n" +
                "• Walmart and Amazon sometimes show a robot check. Opening the store once in Chrome usually clears it.\n" +
                "• Costco and Canadian Tire have no usable free feed: they come from flyers (Flipp) and the AI web search.\n" +
                "• Price history: Amazon has years of it (Keepa / camel). Other stores only have what this app has seen, so watch items you care about.\n" +
                "• Flyer prices can be in-store only, limited quantity or need a membership.",
            color = Dim, fontSize = 13.sp,
        )
        Text("Version ${runCatching { LocalContext.current.packageManager.getPackageInfo(LocalContext.current.packageName, 0).versionName }.getOrNull() ?: "?"}", color = Dim, fontSize = 12.sp)
    }
}

@Composable
fun ToggleRow(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White)
            Text(sub, color = Dim, fontSize = 12.sp)
        }
        Switch(on, set)
    }
}


fun overlayEnabled(ctx: android.content.Context): Boolean {
    val on = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    return on.contains(ctx.packageName + "/") && on.contains("OverlayService")
}

@Composable
fun OverlaySettings(s: AppState) {
    val ctx = LocalContext.current
    val p = s.prefs
    var on by remember { mutableStateOf(p.overlayOn) }
    var all by remember { mutableStateOf(p.overlayEverywhere) }
    // re-check when the screen is shown again after visiting system settings
    var tick by remember { mutableStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val enabled = remember(tick) { overlayEnabled(ctx) }
    Text("Shopping bubble", color = Accent, fontWeight = FontWeight.SemiBold)
    Text("A floating \$ bubble in Amazon, Walmart, Best Buy, Costco, Chrome and Samsung Internet. Tap it on a product page for an instant price check and fake-sale verdict.", color = Dim, fontSize = 13.sp)
    Text(if (enabled) "Accessibility service: ON" else "Accessibility service: OFF (the bubble can't appear until it's on)", color = if (enabled) Accent else Warn, fontWeight = FontWeight.SemiBold)
    val seen = remember(tick) { p.overlaySeen }
    if (enabled && seen.isNotBlank()) Text("Bubble status: $seen", color = Dim, fontSize = 12.sp)
    if (!enabled) {
        Text("1. Tap \"Accessibility settings\" → Installed apps → Price Scout bubble. The switch is greyed out and Android shows \"Restricted setting\": tap OK.\n" +
            "2. Come back and tap \"App info\" → ⋮ menu (top right) → \"Allow restricted settings\" → confirm with your PIN/fingerprint.\n" +
            "3. Tap \"Accessibility settings\" again → Price Scout bubble → turn it on → Allow.", color = Color.White, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }) { Text("App info") }
            Button({ ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Accessibility settings") }
        }
    }
    ToggleRow("Show the bubble", "Turn off to hide it without disabling the service.", on) { on = it; p.overlayOn = it }
    var bsize by remember { mutableStateOf(p.bubbleSizeDp) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Bubble size", color = Color.White, modifier = Modifier.weight(1f))
        listOf("Small" to 32, "Medium" to 40, "Large" to 52).forEach { (n, v) ->
            Pill(n + if (v == bsize) " ✓" else "", if (v == bsize) Color(0xFF13351F) else Card2, if (v == bsize) Accent else Dim) { bsize = v; p.bubbleSizeDp = v }
        }
    }
    ToggleRow("Show in every app", "Also show it outside the shopping apps and browsers listed above (e.g. Canadian Tire, Temu).", all) { all = it; p.overlayEverywhere = it }
    Text("Drag the bubble to move it. Screen text is only read when you tap it; with a Gemini key the text (or a screenshot, if the app hides its text) goes to Gemini to pick out the product.", color = Dim, fontSize = 12.sp)
}
