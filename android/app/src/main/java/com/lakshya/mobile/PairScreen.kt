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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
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
import kotlin.math.roundToInt

private enum class Phase { ENTER, CHECKING, SUCCESS, WRONG }
private const val DIGITS = 6

/**
 * Pair this phone by typing the 6-digit code Lakshya shows (Settings, Connected devices, Pair with a code).
 * Two pills of three digits: each digit pops in, a full group turns lime. The right code merges the pills into one
 * capsule that folds into a check; a wrong code puts a red "!" between them, shakes, and clears.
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
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var code by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(Phase.ENTER) }
    var message by remember { mutableStateOf<String?>(null) }
    var failedCode by remember { mutableStateOf<String?>(null) }
    var pairedAs by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    var editingAddress by remember { mutableStateOf(false) }
    var address by remember(baseUrl) { mutableStateOf(baseUrl) }
    val shake = remember { Animatable(0f) }

    fun showKeyboard() { runCatching { focus.requestFocus() }; keyboard?.show() }
    LaunchedEffect(Unit) { delay(350); showKeyboard() }

    fun submit(c: String) {
        if (c.length != DIGITS || phase == Phase.CHECKING || phase == Phase.SUCCESS) return
        phase = Phase.CHECKING; message = null; failedCode = null
        keyboard?.hide()
        scope.launch {
            val result = try { Api.pair(baseUrl, c) } catch (e: Exception) { PairResult.Refused(Api.friendly(e, baseUrl)) }
            when (result) {
                is PairResult.Paired -> {
                    pairedAs = result.deviceName
                    phase = Phase.SUCCESS
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    delay(1300)   // let the check finish drawing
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
                    code = ""; phase = Phase.ENTER
                    showKeyboard()
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Ink).systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Wordmark(30)
        Spacer(Modifier.height(22.dp))
        Text("Pair with a code", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("In Lakshya on the web, open Settings, Connected devices, and choose Pair with a code. Type the 6 digits it shows.",
            color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(30.dp))

        // The digits: a hidden field takes the keyboard input; the pills draw it.
        Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
            BasicTextField(
                value = code,
                onValueChange = { v ->
                    if (phase == Phase.ENTER || phase == Phase.WRONG) {
                        val d = v.filter(Char::isDigit).take(DIGITS)
                        if (phase == Phase.WRONG) { phase = Phase.ENTER }
                        code = d
                        if (d.length == DIGITS) submit(d)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                singleLine = true,
                modifier = Modifier.size(1.dp).alpha(0f).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "Pairing code, 6 digits" }
            )
            CodePills(code, phase, focused, shake.value, onTap = { if (phase != Phase.SUCCESS) showKeyboard() })
        }

        Spacer(Modifier.height(14.dp))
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

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(enabled = phase == Phase.ENTER || phase == Phase.WRONG, onClick = {
                val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                val d = text.filter(Char::isDigit)
                if (d.length == DIGITS) { code = d; submit(d) } else { message = "The clipboard has no 6-digit code."; failedCode = null }
            }) { Text("Paste code", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }

        Spacer(Modifier.height(28.dp))
        if (editingAddress) {
            OutlinedTextField(address, { address = it.trim() }, label = { Text("Lakshya address") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
            TextButton(onClick = {
                if (address.startsWith("https://") || address.startsWith("http://")) { onBaseUrl(address); editingAddress = false }
                else message = "The address must start with https:// or http://"
            }) { Text("Use this address", color = Lime) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("Connecting to " + baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'), color = Muted, fontSize = 12.sp)
                TextButton(onClick = { editingAddress = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Change", color = TextMain, fontSize = 12.sp) }
            }
        }
        TextButton(onClick = onUseKey, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Use a device key instead", color = Muted, fontSize = 13.sp)
        }
    }
}

/** Two pills of three digits, merging into one capsule and folding into a check on success. */
@Composable
private fun CodePills(code: String, phase: Phase, focused: Boolean, shakeX: Float, onTap: () -> Unit) {
    val success = phase == Phase.SUCCESS
    var folded by remember { mutableStateOf(false) }
    LaunchedEffect(success) { if (success) { delay(450); folded = true } else folded = false }
    val gap by animateDpAsState(if (success) 0.dp else 16.dp, tween(280, easing = FastOutSlowInEasing), label = "gap")
    val inner by animateDpAsState(if (success) 0.dp else 28.dp, tween(280, easing = FastOutSlowInEasing), label = "inner")
    val tilt = rememberInfiniteTransition(label = "checking")
    val wobble by tilt.animateFloat(-2.5f, 2.5f, infiniteRepeatable(tween(260, easing = LinearEasing), RepeatMode.Reverse), label = "wobble")

    Box(contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = !folded,
            enter = fadeIn(tween(150)),
            exit = shrinkHorizontally(tween(340, easing = FastOutSlowInEasing), shrinkTowards = Alignment.CenterHorizontally) + fadeOut(tween(260))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset(shakeX.roundToInt(), 0) }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            ) {
                Group(code, 0, phase, focused, RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = inner, bottomEnd = inner),
                    rotation = if (phase == Phase.CHECKING) wobble else 0f)
                Box(Modifier.width(gap), contentAlignment = Alignment.Center) {
                    when {
                        phase == Phase.WRONG -> Text("!", color = Danger, fontSize = 26.sp, fontWeight = FontWeight.Black)
                        !success -> Text("–", color = Muted, fontSize = 18.sp)
                    }
                }
                Group(code, 3, phase, focused, RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = 28.dp, bottomEnd = 28.dp),
                    rotation = if (phase == Phase.CHECKING) -wobble else 0f)
            }
        }
        AnimatedVisibility(visible = folded, enter = scaleIn(spring(dampingRatio = 0.45f, stiffness = 380f), initialScale = 0.3f) + fadeIn(tween(120))) {
            CheckMark()
        }
    }
}

@Composable
private fun Group(code: String, start: Int, phase: Phase, focused: Boolean, shape: RoundedCornerShape, rotation: Float) {
    val full = code.length >= start + 3 || phase == Phase.SUCCESS
    val wrong = phase == Phase.WRONG
    val fill by animateColorAsState(when { wrong -> Panel2; full -> Lime; else -> Panel2 }, tween(220), label = "fill")
    val ink by animateColorAsState(when { wrong -> TextMain; full -> Navy; else -> TextMain }, tween(220), label = "ink")
    val activeGroup = phase == Phase.ENTER && focused && code.length in start until start + 3
    val edge = when { wrong -> Danger.copy(alpha = 0.8f); activeGroup -> Lime.copy(alpha = 0.55f); full -> Lime; else -> Color(0x26FFFFFF) }
    Row(
        Modifier.graphicsLayer { rotationZ = rotation }.clip(shape).background(fill).border(1.dp, edge, shape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in start until start + 3) Slot(code.getOrNull(i), active = phase == Phase.ENTER && focused && i == code.length, ink = ink)
    }
}

@Composable
private fun Slot(char: Char?, active: Boolean, ink: Color) {
    Box(Modifier.width(32.dp).height(56.dp), contentAlignment = Alignment.Center) {
        when {
            char != null -> key(char) {
                val pop = remember { Animatable(0.55f) }
                LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 520f)) }
                Text(char.toString(), color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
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

/** A lime disc with a check that draws itself. */
@Composable
private fun CheckMark() {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(90); progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    Box(Modifier.size(68.dp).clip(CircleShape).background(Lime), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp)) {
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
