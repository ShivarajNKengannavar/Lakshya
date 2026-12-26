package com.lakshya.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val Ink = Color(0xFF070B16)
val Panel = Color(0xFF121B30)
val Panel2 = Color(0xFF17233F)
val Klein = Color(0xFF002FA7)
val Lime = Color(0xFFD4FF3A)
val Navy = Color(0xFF060A1F)
val TextMain = Color(0xFFF4F6FF)
val Muted = Color(0xFFB3C0DA)
val Ok = Color(0xFF8FE3B5)
val Danger = Color(0xFFFF8D6F)

/** One typeface everywhere, same as the web app: Unbounded (OFL licence), bundled in res/font. */
val Unbounded = FontFamily(
    Font(R.font.unbounded_regular, FontWeight.Normal),
    Font(R.font.unbounded_medium, FontWeight.Medium),
    Font(R.font.unbounded_semibold, FontWeight.SemiBold),
    Font(R.font.unbounded_bold, FontWeight.Bold),
    Font(R.font.unbounded_black, FontWeight.Black),
)

/** Material's default text styles in Unbounded. It is a wide face, so a touch smaller with no extra tracking. */
val LakshyaType: Typography = Typography().let { t ->
    fun TextStyle.u() = copy(fontFamily = Unbounded, fontSize = fontSize * 0.92f, letterSpacing = 0.sp)
    Typography(
        displayLarge = t.displayLarge.u(), displayMedium = t.displayMedium.u(), displaySmall = t.displaySmall.u(),
        headlineLarge = t.headlineLarge.u(), headlineMedium = t.headlineMedium.u(), headlineSmall = t.headlineSmall.u(),
        titleLarge = t.titleLarge.u(), titleMedium = t.titleMedium.u(), titleSmall = t.titleSmall.u(),
        bodyLarge = t.bodyLarge.u(), bodyMedium = t.bodyMedium.u(), bodySmall = t.bodySmall.u(),
        labelLarge = t.labelLarge.u(), labelMedium = t.labelMedium.u(), labelSmall = t.labelSmall.u(),
    )
}

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val store = Store(this)
        if (store.configured) AlertWorker.schedule(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Lime, onPrimary = Navy, secondary = Klein, onSecondary = Color.White,
                background = Ink, onBackground = TextMain, surface = Panel, onSurface = TextMain,
                surfaceVariant = Panel2, onSurfaceVariant = Muted, error = Danger
            ), typography = LakshyaType) { App(store) }
        }
    }
}

@Composable
fun App(store: Store) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var intro by rememberSaveable { mutableStateOf(prefs.introForStart()) }
    var configured by remember { mutableStateOf(store.configured) }
    intro?.let { kind -> IntroScreen(short = kind == "short") { prefs.introSeen = true; intro = null }; return }
    if (!configured) SetupScreen(store) { configured = true }
    else Home(store, prefs, onWatchIntro = { intro = "full" }) { store.clear(); AlertWorker.cancel(context); configured = false }
}

/** Opens the full Lakshya website (Discover, Profile, résumés...) in the phone's browser. */
fun openWebsite(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private val KEY_PATTERN = Regex("^(lkd|jpd)_[A-Za-z0-9_-]{43}$")

/** The hosted Lakshya app. People running Lakshya themselves can type their own address instead. */
private const val DEFAULT_URL = "https://lakshya-misl.onrender.com"

@Composable
fun Wordmark(size: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // brand kit v2 mark (eye, road, target), drawn for dark backgrounds
        Image(painterResource(R.drawable.lakshya_mark), contentDescription = null,
            modifier = Modifier.height((size * 1.45).dp).width((size * 1.45 * 120 / 105).dp))
        Spacer(Modifier.width((size * 0.3).dp))
        Text("lakshya", color = TextMain, fontSize = size.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
    }
}

/** Checks the key works, saves the connection and starts alert checks (shared by pairing code and device key). */
suspend fun finishSetup(context: android.content.Context, store: Store, url: String, key: String) {
    val api = Api(url, key)
    api.approvals()
    val (alerts, _) = api.alerts()
    store.baseUrl = url; store.deviceKey = key
    store.lastNotifiedId = alerts.maxOfOrNull { it.id } ?: 0L // only alerts from now on
    AlertWorker.schedule(context)
}

@Composable
fun SetupScreen(store: Store, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(store.baseUrl.ifBlank { DEFAULT_URL }) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var useKey by rememberSaveable { mutableStateOf(false) }
    if (!useKey) {
        PairScreen(baseUrl = url, onBaseUrl = { url = it }, onPaired = { k, _ -> finishSetup(context, store, url, k); onDone() }, onUseKey = { useKey = true })
        return
    }
    Column(
        Modifier.fillMaxSize().background(Ink).systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Wordmark(30)
        Spacer(Modifier.height(18.dp))
        Text("Approve jobs from your phone.", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Open Lakshya on the web, go to Settings, Connected devices, choose Phone app and Create key. Paste it below.",
            color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(url, { url = it.trim() }, label = { Text("Lakshya address") },
            placeholder = { Text(DEFAULT_URL) }, singleLine = true,
            supportingText = { Text("Already filled in. Change it only if you run Lakshya on your own computer.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(key, { key = it.trim() }, label = { Text("Device key") }, placeholder = { Text("lkd_…") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Danger, fontSize = 13.sp, lineHeight = 18.sp) }
        Spacer(Modifier.height(20.dp))
        Button(
            enabled = !busy,
            onClick = {
                if (!url.startsWith("http://") && !url.startsWith("https://")) { error = "The address must start with http:// or https://"; return@Button }
                if (!KEY_PATTERN.matches(key)) { error = "That doesn't look like a Lakshya device key. It starts with lkd_ and is 47 characters long."; return@Button }
                busy = true; error = null
                scope.launch {
                    try {
                        finishSetup(context, store, url, key)
                        onDone()
                    } catch (e: Exception) {
                        error = Api.friendly(e, url)
                    } finally { busy = false }
                }
            },
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp)
        ) { Text(if (busy) "Connecting…" else "Connect", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        TextButton(onClick = { useKey = false; error = null }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)) {
            Text("Pair with a code instead", color = Lime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(store: Store, prefs: AppPrefs, onWatchIntro: () -> Unit, onDisconnect: () -> Unit) {
    val context = LocalContext.current
    val api = remember { Api(store.baseUrl, store.deviceKey) }
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var approvals by remember { mutableStateOf<List<Approval>>(emptyList()) }
    var alerts by remember { mutableStateOf<List<Alert>>(emptyList()) }
    var unread by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        loading = true
        try {
            approvals = api.approvals()
            val (a, u) = api.alerts(); alerts = a; unread = u
            mode = api.mode()
            error = null
        } catch (e: Exception) { error = Api.friendly(e, store.baseUrl) } finally { loading = false }
    }
    fun act(done: String, block: suspend () -> Unit) {
        scope.launch {
            try { block(); load(); snack.showSnackbar(done) } catch (e: Exception) { snack.showSnackbar(Api.friendly(e, store.baseUrl)) }
        }
    }
    LaunchedEffect(Unit) { load() }
    val waiting = approvals.filter { it.status == "READY_FOR_REVIEW" }
    val approved = approvals.filter { it.status == "APPROVED" }
    val tabs = listOf("Approvals" to "◎", "Applying" to "➤", "Alerts" to "●", "Settings" to "⚙")

    Scaffold(
        containerColor = Ink,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Wordmark(22)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { openWebsite(context, store.baseUrl) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text("Full site ↗", color = Lime, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                tabs.forEachIndexed { i, (label, glyph) ->
                    val count = when (i) { 0 -> waiting.size; 2 -> unread; else -> 0 }
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = {
                            tab = i
                            if (i == 2 && unread > 0) scope.launch { runCatching { api.markAllRead() }; unread = 0 }
                        },
                        icon = { BadgedBox(badge = { if (count > 0) Badge(containerColor = Lime, contentColor = Navy) { Text("$count") } }) { Text(glyph, fontSize = 18.sp) } },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TextMain, selectedTextColor = TextMain, indicatorColor = Klein,
                            unselectedIconColor = Muted, unselectedTextColor = Muted
                        )
                    )
                }
            }
        }
    ) { pad ->
        PullToRefreshBox(isRefreshing = loading, onRefresh = { scope.launch { load() } }, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                error?.let { msg -> item { Banner(msg) } }
                when (tab) {
                    0 -> {
                        item { Heading("Waiting for you", "Swipe right to approve, left to skip.") }
                        if (waiting.isEmpty() && error == null) item { Empty("Nothing waiting. New matches appear here when Lakshya finds them.") }
                        items(waiting, key = { it.id }) { a ->
                            SwipeCard(a,
                                onApprove = { act("Approved.") { api.approve(a.id) } },
                                onSkip = { act("Skipped.") { api.skip(a.id) } })
                        }
                    }
                    1 -> {
                        item { Heading("Approved", "Auto-apply runs in the cloud or in Chrome on your computer.") }
                        if (approved.isEmpty() && error == null) item { Empty("No approved jobs yet.") }
                        items(approved, key = { it.id }) { a -> ApplyingCard(a, mode, onRetry = { act("Queued again.") { api.retry(a.id) } }) }
                    }
                    2 -> {
                        item { Heading("Alerts", "New matches and application updates.") }
                        if (alerts.isEmpty() && error == null) item { Empty("You're all caught up.") }
                        items(alerts, key = { it.id }) { n -> AlertCard(n) }
                    }
                    else -> item { SettingsPanel(store, prefs, mode, onMode = { m -> act("Auto-apply mode saved.") { mode = api.setMode(m) } }, onWatchIntro = onWatchIntro, onDisconnect = onDisconnect) }
                }
            }
        }
    }
}

@Composable fun Heading(title: String, sub: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(title, color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Black)
        Text(sub, color = Muted, fontSize = 14.sp)
    }
}
@Composable fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(20.dp)).background(Panel).padding(24.dp)) { Text(text, color = Muted, fontSize = 14.sp) }
}
@Composable fun Banner(text: String) {
    Box(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(14.dp)).background(Danger.copy(alpha = 0.15f)).padding(14.dp)) {
        Text(text, color = Danger, fontSize = 13.sp, lineHeight = 18.sp)
    }
}
@Composable fun Chip(text: String, fill: Color, content: Color, outline: Color? = null) {
    Box(Modifier.padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(99.dp)).background(fill)
        .then(if (outline != null) Modifier.border(1.dp, outline, RoundedCornerShape(99.dp)) else Modifier)
        .padding(horizontal = 10.dp, vertical = 5.dp)) { Text(text, color = content, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

/** "Role: X · Skills: a, b · Level: entry" as chips. Lime only for the matched skills (a "win"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Reasons(reasons: String) {
    val parts = reasons.split(" · ").associate { p -> p.substringBefore(": ") to p.substringAfter(": ", "") }
    FlowRow {
        parts["Role"]?.takeIf { it.isNotBlank() }?.let { Chip(it, Klein, Color.White) }
        parts["Skills"]?.split(", ")?.filter { it.isNotBlank() }?.forEach { Chip("✓ $it", Lime.copy(alpha = 0.12f), Lime, Lime.copy(alpha = 0.5f)) }
        parts["Level"]?.takeIf { it.isNotBlank() }?.let { Chip("Level: $it", Color.Transparent, Muted, Muted.copy(alpha = 0.4f)) }
    }
}

@Composable
fun SwipeCard(item: Approval, onApprove: () -> Unit, onSkip: () -> Unit) {
    val offset = remember(item.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = 280f
    val job = item.job
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val right = offset.value >= 0f
        Row(
            Modifier.matchParentSize().clip(RoundedCornerShape(24.dp)).background(if (right) Lime else Danger)
                .alpha((abs(offset.value) / threshold).coerceIn(0f, 1f)).padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (right) Arrangement.Start else Arrangement.End
        ) { Text(if (right) "APPROVE ✓" else "SKIP ✕", color = Navy, fontWeight = FontWeight.Black, fontSize = 18.sp) }
        Column(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }
                .clip(RoundedCornerShape(24.dp)).background(Panel)
                .semantics { contentDescription = "Job card. Swipe right to approve, left to skip." }
                .pointerInput(item.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                when {
                                    offset.value > threshold -> { offset.animateTo(1600f); onApprove() }
                                    offset.value < -threshold -> { offset.animateTo(-1600f); onSkip() }
                                    else -> offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } }
                    ) { change, drag -> change.consume(); scope.launch { offset.snapTo(offset.value + drag) } }
                }
                .padding(20.dp)
        ) {
            Text(listOfNotNull(job?.company?.ifBlank { null }, job?.location?.ifBlank { null }).joinToString(" · ").ifBlank { "Unknown company" },
                color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(job?.title ?: "Listing no longer available", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Reasons(item.matchReasons)
            if (!job?.snippet.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(job!!.snippet, color = Muted, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
            }
            item.resumeLabel?.let { label ->
                Spacer(Modifier.height(8.dp))
                Text("Résumé: $label" + if (item.resumeAuto) " · best match" else "", color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))
            Row {
                OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)) { Text("Skip", color = TextMain) }
                Spacer(Modifier.width(10.dp))
                Button(onClick = onApprove, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp)) { Text("Approve", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

fun applyStatus(a: Approval, mode: String?): Pair<String, Color> {
    if (!a.supported) return "Apply yourself: auto-apply doesn't support this site" to Muted
    return when (a.applyState) {
        "FILLING" -> "Filling the application now…" to TextMain
        "REVIEW" -> (a.applyNote ?: "Filled. Check it and press Submit yourself.") to TextMain
        "SUBMITTED" -> "Submitted" to Ok
        "NEEDS_YOU" -> (a.applyNote ?: "Needs you") to Danger
        "FAILED" -> if (a.applyAttempts >= 3) ((a.applyNote ?: "Auto-apply couldn't finish.") + " Apply yourself.") to Danger
                    else "Will try again (${a.applyAttempts}/3). ${a.applyNote ?: ""}" to Muted
        else -> if (mode == null || mode == "OFF") "Auto-apply is off" to Muted else "Waiting for auto-apply" to Muted
    }
}

@Composable
fun ApplyingCard(a: Approval, mode: String?, onRetry: () -> Unit) {
    val context = LocalContext.current
    val (status, color) = applyStatus(a, mode)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp).clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
        Text(a.job?.title ?: "Listing no longer available", color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(a.job?.company ?: "", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Text(status, color = color, fontSize = 14.sp, lineHeight = 19.sp)
        a.resumeLabel?.let { Text("Résumé: $it", color = Muted, fontSize = 13.sp) }
        Spacer(Modifier.height(12.dp))
        Row {
            if (a.applyState in listOf("NEEDS_YOU", "FAILED", "REVIEW")) {
                OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(22.dp)) { Text("Try again", color = TextMain) }
                Spacer(Modifier.width(8.dp))
            }
            a.job?.url?.takeIf { it.startsWith("https://") }?.let { url ->
                OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }, shape = RoundedCornerShape(22.dp)) {
                    Text("Open job", color = TextMain)
                }
            }
        }
    }
}

@Composable
fun AlertCard(n: Alert) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
        .background(if (n.read) Panel else Panel2).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!n.read) { Box(Modifier.size(8.dp).clip(CircleShape).background(Lime)); Spacer(Modifier.width(8.dp)) }
            Text(n.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        if (n.body.isNotBlank()) { Spacer(Modifier.height(4.dp)); Text(n.body, color = Muted, fontSize = 13.sp, lineHeight = 18.sp) }
        Spacer(Modifier.height(6.dp))
        Text(localTime(n.createdAt), color = Muted.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}

/** "2026-12-24T16:30:05.123Z" -> "24 Dec, 22:00" in the phone's own time zone. */
fun localTime(iso: String): String = runCatching {
    java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm"))
}.getOrDefault(iso.take(16).replace('T', ' '))

@Composable
fun SettingsPanel(store: Store, prefs: AppPrefs, mode: String?, onMode: (String) -> Unit, onWatchIntro: () -> Unit, onDisconnect: () -> Unit) {
    val context = LocalContext.current
    val modes = listOf("OFF" to "Off", "PRACTICE" to "Practice", "AUTO_SUBMIT" to "Auto-submit")
    var introMode by remember { mutableStateOf(prefs.introMode) }
    val introModes = listOf("auto" to "Auto", "full" to "Full", "short" to "Short", "off" to "Off")
    Column(Modifier.padding(16.dp)) {
        Heading("Settings", "Applies to every approved job.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
            Text("AUTO-APPLY", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (value, label) ->
                    SegmentedButton(selected = mode == value, onClick = { onMode(value) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = modes.size),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = Klein, activeContentColor = Color.White,
                            inactiveContainerColor = Color.Transparent, inactiveContentColor = TextMain),
                        icon = {}) {   // the blue fill marks the choice; no tick, so 'Auto-submit' fits on one line in Unbounded
                        Text(label, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(when (mode) {
                "PRACTICE" -> "Lakshya fills each approved form and stops. You check it and press Submit."
                "AUTO_SUBMIT" -> "Lakshya submits when every question has a known answer, and saves the confirmation."
                else -> "Approved jobs wait for you to apply yourself."
            }, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
            Text("FULL LAKSHYA", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text("Discover, your profile, résumés and the job-site searches are on the website. It works in your phone's browser. In Chrome, ⋮ → Add to Home screen gives it its own icon.",
                color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { openWebsite(context, store.baseUrl) }, shape = RoundedCornerShape(22.dp)) { Text("Open full Lakshya ↗", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
            Text("INTRO", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                introModes.forEachIndexed { i, (value, label) ->
                    SegmentedButton(selected = introMode == value, onClick = { prefs.introMode = value; introMode = value },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = introModes.size),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = Klein, activeContentColor = Color.White,
                            inactiveContainerColor = Color.Transparent, inactiveContentColor = TextMain),
                        icon = {}) { Text(label, fontSize = 12.sp, maxLines = 1, softWrap = false) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(when (introMode) {
                "full" -> "The full film every time the app opens."
                "short" -> "The 2-second version every time the app opens."
                "off" -> "The app opens straight to your approvals."
                else -> "The full film the first time, then the 2-second version."
            }, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onWatchIntro, shape = RoundedCornerShape(22.dp)) { Text("▶ Watch the intro", color = TextMain) }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(18.dp)) {
            Text("CONNECTION", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(8.dp))
            Text(store.baseUrl, color = TextMain, fontSize = 14.sp)
            Text("Device key ${store.deviceKey.take(8)}…", color = Muted, fontSize = 13.sp)
            Text("New alerts are checked about once an hour while Lakshya is reachable.", color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onDisconnect, shape = RoundedCornerShape(22.dp)) { Text("Disconnect this phone", color = Danger) }
        }
    }
}
