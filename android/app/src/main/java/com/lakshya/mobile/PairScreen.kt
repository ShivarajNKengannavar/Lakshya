package com.lakshya.mobile

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Phase { ENTER, CHECKING, SUCCESS, WRONG }
private const val DIGITS = 6
private val Sky = Color(0xFF7EA2FF)

/**
 * Pair this phone by typing the 6-digit code Lakshya shows (Settings, Connected devices, Pair with a code).
 * A premium screen: a slowly drifting aurora behind glass pills, Lakshya's own number pad (a haptic tick per key,
 * so the system keyboard never covers the code), a light sweep while it checks, and on success the pills merge
 * into a check that draws itself inside a particle burst. A wrong code glows red, shows "!", shakes and buzzes.
 */
@Composable
fun PairScreen(
    baseUrl: String,
    onBaseUrl: (String) -> Unit,
    onPaired: suspend (key: String, deviceName: String) -> Unit,
    onUseKey: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var code by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(Phase.ENTER) }
    var message by remember { mutableStateOf<String?>(null) }
    var failedCode by remember { mutableStateOf<String?>(null) }
    var pairedAs by remember { mutableStateOf<String?>(null) }
    var editingAddress by remember { mutableStateOf(false) }
    var address by remember(baseUrl) { mutableStateOf(baseUrl) }
    val shake = remember { Animatable(0f) }
    val typing = phase == Phase.ENTER || phase == Phase.WRONG

    fun submit(c: String) {
        if (c.length != DIGITS || phase == Phase.CHECKING || phase == Phase.SUCCESS) return
        phase = Phase.CHECKING; message = null; failedCode = null
        scope.launch {
            val result = try { Api.pair(baseUrl, c) } catch (e: Exception) { PairResult.Refused(Api.friendly(e, baseUrl)) }
            when (result) {
                is PairResult.Paired -> {
                    pairedAs = result.deviceName
                    phase = Phase.SUCCESS
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    delay(1900)   // let the merge, check and burst play
                    try { onPaired(result.key, result.deviceName) }
                    catch (e: Exception) { phase = Phase.WRONG; message = Api.friendly(e, baseUrl) }
                }
                is PairResult.Wrong, is PairResult.Refused -> {
                    phase = Phase.WRONG
                    if (result is PairResult.Wrong) {
                        failedCode = c
                        message = "didn't match · ${result.triesLeft} attempt${if (result.triesLeft == 1) "" else "s"} left"
                    } else message = (result as PairResult.Refused).message
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    shake.animateTo(0f, keyframes {
                        durationMillis = 460
                        -16f at 50; 16f at 115; -11f at 180; 11f at 245; -5f at 320; 0f at 460
                    })
                    delay(650)
                    code = ""
                }
            }
        }
    }
    fun type(d: Char) {
        if (!typing || code.length >= DIGITS) return
        if (phase == Phase.WRONG) phase = Phase.ENTER
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        code += d
        if (code.length == DIGITS) submit(code)
    }
    fun erase() {
        if (!typing || code.isEmpty()) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        code = code.dropLast(1)
    }
    fun paste() {
        if (!typing) return
        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val d = text.filter(Char::isDigit)
        if (d.length == DIGITS) { code = d; submit(d) } else { message = "The clipboard has no 6-digit code."; failedCode = null }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        Aurora(phase)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.6f))
            Wordmark(26)
            Spacer(Modifier.height(18.dp))
            Text(if (phase == Phase.SUCCESS) "CONNECTED" else "PAIR THIS PHONE", color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Spacer(Modifier.height(6.dp))
            Text(if (phase == Phase.SUCCESS) "You're paired" else "Enter the 6-digit code", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("On the website: Settings, Connected devices, Pair with a code.",
                color = Muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))

            Box(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = "Pairing code, ${code.length} of 6 digits typed" },
                contentAlignment = Alignment.Center) {
                CodePills(code, phase, shake.value)
            }

            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.Center) {
                when {
                    phase == Phase.CHECKING -> Text("Checking…", color = Muted, fontSize = 13.sp)
                    phase == Phase.SUCCESS -> Text("Paired" + (pairedAs?.let { " as \"$it\"" } ?: ""), color = Lime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    message != null -> Text(
                        buildAnnotatedString {
                            failedCode?.let { withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(it.take(3) + " " + it.drop(3)) }; append(" ") }
                            append(message!!)
                        },
                        color = Danger, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.weight(0.4f))
            Keypad(enabled = typing, canErase = code.isNotEmpty(), onDigit = ::type, onErase = ::erase, onPaste = ::paste,
                modifier = Modifier.alpha(if (phase == Phase.SUCCESS) 0.25f else 1f))
            Spacer(Modifier.height(14.dp))

            if (editingAddress) {
                OutlinedTextField(address, { address = it.trim() }, label = { Text("Lakshya address") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
                TextButton(onClick = {
                    if (address.startsWith("https://") || address.startsWith("http://")) { onBaseUrl(address); editingAddress = false }
                    else message = "The address must start with https:// or http://"
                }) { Text("Use this address", color = Lime) }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'), color = Muted, fontSize = 11.sp, maxLines = 1)
                    TextButton(onClick = { editingAddress = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Change", color = TextMain, fontSize = 11.sp) }
                    Text("·", color = Muted, fontSize = 11.sp)
                    TextButton(onClick = onUseKey, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Use a key", color = TextMain, fontSize = 11.sp) }
                }
            }
        }
    }
}

/** Two soft light blobs (lime and blue) drifting slowly behind everything; red on a wrong code, all lime on success. */
@Composable
private fun Aurora(phase: Phase) {
    val t = rememberInfiniteTransition(label = "aurora")
    val a by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "a")
    val first by animateColorAsState(when (phase) { Phase.WRONG -> Danger; else -> Lime }, tween(400), label = "c1")
    val second by animateColorAsState(when (phase) { Phase.WRONG -> Danger; Phase.SUCCESS -> Lime; else -> Sky }, tween(400), label = "c2")
    val strength by animateFloatAsState(if (phase == Phase.SUCCESS) 0.34f else 0.2f, tween(600), label = "s")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val p1 = Offset(w * (0.3f + 0.18f * cos(a)), h * (0.28f + 0.07f * sin(a * 2)))
        val p2 = Offset(w * (0.72f + 0.16f * sin(a)), h * (0.42f + 0.08f * cos(a)))
        drawCircle(Brush.radialGradient(listOf(first.copy(alpha = strength), Color.Transparent), p1, w * 0.62f), w * 0.62f, p1)
        drawCircle(Brush.radialGradient(listOf(second.copy(alpha = strength * 0.9f), Color.Transparent), p2, w * 0.7f), w * 0.7f, p2)
    }
}

/** Lakshya's number pad: 1-9, paste, 0, delete. Round glass keys that dip when pressed. */
@Composable
private fun Keypad(enabled: Boolean, canErase: Boolean, onDigit: (Char) -> Unit, onErase: () -> Unit, onPaste: () -> Unit, modifier: Modifier = Modifier) {
    val rows = listOf("123", "456", "789")
    Column(modifier.widthIn(max = 320.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                r.forEach { d -> Key(Modifier.weight(1f), enabled, d.toString(), onClick = { onDigit(d) }) { Text(d.toString(), color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.SemiBold) } }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key(Modifier.weight(1f), enabled, "Paste code", glass = false, onClick = onPaste) { Text("Paste", color = Lime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            Key(Modifier.weight(1f), enabled, "0", onClick = { onDigit('0') }) { Text("0", color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.SemiBold) }
            Key(Modifier.weight(1f), enabled && canErase, "Delete", glass = false, onClick = onErase) { Text("⌫", color = TextMain, fontSize = 22.sp) }
        }
    }
}

@Composable
private fun Key(modifier: Modifier, enabled: Boolean, label: String, glass: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "press")
    val fill by animateColorAsState(if (pressed) Lime.copy(alpha = 0.22f) else if (glass) Color(0x14FFFFFF) else Color.Transparent, tween(90), label = "fill")
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.height(60.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(fill)
            .then(if (glass) Modifier.border(1.dp, Color(0x1AFFFFFF), shape) else Modifier)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Two glass pills of three digits. A light sweeps across while checking; on success they merge and fold into a check. */
@Composable
private fun CodePills(code: String, phase: Phase, shakeX: Float) {
    val success = phase == Phase.SUCCESS
    var folded by remember { mutableStateOf(false) }
    LaunchedEffect(success) { if (success) { delay(500); folded = true } else folded = false }
    val gap by animateDpAsState(if (success) 0.dp else 18.dp, tween(300, easing = FastOutSlowInEasing), label = "gap")
    val inner by animateDpAsState(if (success) 0.dp else 26.dp, tween(300, easing = FastOutSlowInEasing), label = "inner")
    val sweepT = rememberInfiniteTransition(label = "sweep")
    val sweep by sweepT.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sweep")
    val checking = phase == Phase.CHECKING

    Box(contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = !folded,
            enter = fadeIn(tween(150)),
            exit = shrinkHorizontally(tween(360, easing = FastOutSlowInEasing), shrinkTowards = Alignment.CenterHorizontally) + fadeOut(tween(280))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.offset { IntOffset(shakeX.roundToInt(), 0) }.drawWithContent {
                    drawContent()
                    if (checking) {
                        val x = size.width * sweep
                        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent),
                            start = Offset(x - size.width * 0.25f, 0f), end = Offset(x + size.width * 0.25f, size.height)))
                    }
                }
            ) {
                Group(code, 0, phase, RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = inner, bottomEnd = inner))
                Box(Modifier.width(gap), contentAlignment = Alignment.Center) {
                    when {
                        phase == Phase.WRONG -> Text("!", color = Danger, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        !success -> Box(Modifier.size(6.dp).clip(CircleShape).background(Lime.copy(alpha = 0.7f)))
                    }
                }
                Group(code, 3, phase, RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = 26.dp, bottomEnd = 26.dp))
            }
        }
        if (folded) Burst()
        AnimatedVisibility(visible = folded, enter = scaleIn(spring(dampingRatio = 0.42f, stiffness = 360f), initialScale = 0.3f) + fadeIn(tween(120))) {
            CheckMark()
        }
    }
}

@Composable
private fun Group(code: String, start: Int, phase: Phase, shape: RoundedCornerShape) {
    val full = code.length >= start + 3 || phase == Phase.SUCCESS
    val wrong = phase == Phase.WRONG
    val fill by animateColorAsState(when { wrong -> Danger.copy(alpha = 0.14f); full -> Lime; else -> Color(0x12FFFFFF) }, tween(220), label = "fill")
    val ink by animateColorAsState(when { wrong -> TextMain; full -> Navy; else -> TextMain }, tween(220), label = "ink")
    val activeGroup = phase == Phase.ENTER && code.length in start until start + 3
    val edge = when { wrong -> Danger.copy(alpha = 0.85f); activeGroup -> Lime.copy(alpha = 0.6f); full -> Lime; else -> Color(0x22FFFFFF) }
    val glow = rememberInfiniteTransition(label = "glow")
    val g by glow.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "g")
    Row(
        Modifier
            .drawWithContent {
                if (activeGroup) drawRoundRect(Lime.copy(alpha = g * 0.25f), topLeft = Offset(-6f, -6f),
                    size = androidx.compose.ui.geometry.Size(size.width + 12f, size.height + 12f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + 6f))
                drawContent()
            }
            .clip(shape).background(fill).border(1.dp, edge, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in start until start + 3) Slot(code.getOrNull(i), active = phase == Phase.ENTER && i == code.length, ink = ink)
    }
}

@Composable
private fun Slot(char: Char?, active: Boolean, ink: Color) {
    Box(Modifier.width(32.dp).height(58.dp), contentAlignment = Alignment.Center) {
        when {
            char != null -> key(char) {
                val rise = remember { Animatable(1f) }
                LaunchedEffect(Unit) { rise.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 600f)) }
                Text(char.toString(), color = ink, fontSize = 27.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer { translationY = rise.value * 34f; alpha = 1f - rise.value * 0.8f; scaleX = 1f - rise.value * 0.3f; scaleY = 1f - rise.value * 0.3f })
            }
            active -> {
                val blink = rememberInfiniteTransition(label = "caret")
                val a by blink.animateFloat(1f, 0f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "caret")
                Box(Modifier.width(2.dp).height(26.dp).alpha(a).background(Lime))
            }
            else -> Box(Modifier.size(5.dp).clip(CircleShape).background(Muted.copy(alpha = 0.45f)))
        }
    }
}

/** Fourteen sparks flying out from the check. */
@Composable
private fun Burst() {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.size(200.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        for (i in 0 until 14) {
            val ang = (i / 14f) * 2 * PI.toFloat() + 0.2f
            val dist = size.width * (0.18f + 0.3f * p.value) * (if (i % 2 == 0) 1f else 0.78f)
            val pos = c + Offset(cos(ang) * dist, sin(ang) * dist)
            drawCircle(if (i % 2 == 0) Lime else Sky, radius = (if (i % 2 == 0) 6f else 4f) * (1f - p.value * 0.6f), center = pos, alpha = 1f - p.value)
        }
    }
}

/** A lime disc with a soft halo and a check that draws itself. */
@Composable
private fun CheckMark() {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(120); progress.animateTo(1f, tween(440, easing = FastOutSlowInEasing)) }
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Lime.copy(alpha = 0.35f), Color.Transparent))))
        Box(Modifier.size(72.dp).clip(CircleShape).background(Lime), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(36.dp)) {
                val a = Offset(size.width * 0.12f, size.height * 0.54f)
                val b = Offset(size.width * 0.40f, size.height * 0.80f)
                val c = Offset(size.width * 0.90f, size.height * 0.22f)
                val first = (b - a).getDistance(); val second = (c - b).getDistance()
                val drawn = progress.value * (first + second)
                val stroke = size.width * 0.13f
                if (drawn > 0f) drawLine(Navy, a, if (drawn < first) a + (b - a) * (drawn / first) else b, stroke, StrokeCap.Round)
                if (drawn > first) drawLine(Navy, b, b + (c - b) * ((drawn - first) / second), stroke, StrokeCap.Round)
            }
        }
    }
}
