// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.ui.theme.InayaOnSurface
import com.soriful.inaya.ui.theme.InayaOnSurfaceDim
import com.soriful.inaya.ui.theme.InayaPeach
import com.soriful.inaya.ui.theme.InayaPeachSoft
import com.soriful.inaya.ui.theme.InayaSage
import com.soriful.inaya.ui.theme.InayaSurfaceHi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun CallRoute(
    onOpenSettings: () -> Unit,
    onOpenMemories: () -> Unit,
    vm: CallViewModel = viewModel()
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val composerFocus = remember { FocusRequester() }
    var input by rememberSaveable { mutableStateOf("") }

    val attachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            vm.showBanner("No file selected.")
            runCatching { composerFocus.requestFocus() }
        } else {
            scope.launch {
                val result = withContext(Dispatchers.IO) { readTextAttachment(context, uri) }
                when (result) {
                    is AttachmentResult.Ok -> {
                        val room = (CallViewModel.MAX_MESSAGE_CHARS - input.length).coerceAtLeast(0)
                        if (room <= 0) {
                            vm.showBanner("Message is already at the ${CallViewModel.MAX_MESSAGE_CHARS} character limit.")
                        } else {
                            val add = result.text.take(room)
                            input = if (input.isBlank()) add else input.trimEnd() + "\n" + add
                            vm.showBanner(
                                if (add.length < result.text.length) "File added (shortened to the message limit)."
                                else "File added to the draft."
                            )
                        }
                    }
                    AttachmentResult.Unsupported -> vm.showBanner("Unsupported file format. Pick a plain text file (.txt, .md, .json, .csv).")
                    AttachmentResult.TooLarge -> vm.showBanner("File is too large (max 64 KB).")
                    AttachmentResult.Empty -> vm.showBanner("The selected file is empty.")
                    AttachmentResult.Error -> vm.showBanner("Could not read that file. Try another file.")
                }
                runCatching { composerFocus.requestFocus() }
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) vm.onVoiceResult(text) else vm.setListening(false)
        } else {
            vm.setListening(false)
        }
    }

    fun launchGoogleSpeech() {
        vm.setListening(true)
        val locale = vm.sttLocale()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PROMPT, if (locale.language == "bn") "ইনায়ার সাথে কথা বলুন…" else "Speak to Inaya…")
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            vm.setListening(false)
            vm.showWarningBanner("Could not start voice input on this device.")
        }
    }

    vm.onGoogleSttFallback = { launchGoogleSpeech() }

    fun startGroqRecording() {
        val ok = vm.startRecording()
        if (!ok) {
            vm.showWarningBanner("Could not start recording. Falling back to device speech recognition.")
            launchGoogleSpeech()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (vm.groqSttAvailable()) startGroqRecording() else launchGoogleSpeech()
        } else vm.showBanner("Microphone permission is needed for voice input.")
    }

    fun onMicClick() {
        if (state.listening || state.recording || state.transcribing) return
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (vm.groqSttAvailable()) startGroqRecording() else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            if (intent.resolveActivity(context.packageManager) == null) {
                vm.showBanner("Speech recognition is not available on this device.")
                return
            }
            launchGoogleSpeech()
        }
    }

    CallScreen(
        state = state,
        avatar = vm.avatar,
        input = input,
        onInputChange = {
            input = it
            if (it.isNotBlank()) vm.noteUserActivity()
        },
        onSend = {
            val text = input.trim()
            if (text.isNotEmpty() && !state.thinking && text.length <= CallViewModel.MAX_MESSAGE_CHARS) {
                vm.sendMessage(text)
                input = ""
            }
        },
        onAttach = {
            runCatching { attachLauncher.launch(arrayOf("*/*")) }
                .onFailure {
                    vm.showBanner("No file picker is available on this device.")
                    runCatching { composerFocus.requestFocus() }
                }
        },
        onClearDraft = {
            input = ""
            runCatching { composerFocus.requestFocus() }
        },
        focusRequester = composerFocus,
        onMicClick = ::onMicClick,
        onStopRecording = vm::stopRecordingAndTranscribe,
        onPauseRecording = vm::pauseRecording,
        onResumeRecording = vm::resumeRecording,
        onCancelRecording = vm::cancelRecording,
        onToggleMute = vm::toggleMute,
        onOpenSettings = onOpenSettings,
        onOpenMemories = onOpenMemories,
        onDismissBanner = vm::clearBanner,
        onRetry = vm::retryLast
    )
}

@Composable
private fun CallScreen(
    state: CallViewModel.UiState,
    avatar: AvatarController,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit = {},
    onClearDraft: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    onMicClick: () -> Unit,
    onStopRecording: () -> Unit = {},
    onPauseRecording: () -> Unit = {},
    onResumeRecording: () -> Unit = {},
    onCancelRecording: () -> Unit = {},
    onToggleMute: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMemories: () -> Unit,
    onDismissBanner: () -> Unit,
    onRetry: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // ---------- Top ~68%: live avatar stage ----------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.68f)
        ) {
            AvatarStage(avatar = avatar, modifier = Modifier.fillMaxSize())

            // Soft top/bottom scrims so the glass controls stay readable.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x66140E0C),
                            0.22f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to Color(0x99140E0C)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(state)
                // Only show the memory badge when memories exist; no "0 memories" pill.
                if (state.memoryCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    GlassPill(onClick = onOpenMemories) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = InayaPeachSoft,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.memoryCount == 1) "1 memory" else "${state.memoryCount} memories",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassIconButton(
                    icon = if (state.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = if (state.muted) "Unmute voice" else "Mute voice",
                    highlighted = state.muted,
                    onClick = onToggleMute
                )
                Spacer(Modifier.width(8.dp))
                GlassIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    highlighted = false,
                    onClick = onOpenSettings
                )
            }

        }

        // ---------- Bottom ~32%: chat + subtitles + input ----------
        ChatPanel(
            state = state,
            input = input,
            onInputChange = onInputChange,
            onSend = onSend,
            onAttach = onAttach,
            onClearDraft = onClearDraft,
            focusRequester = focusRequester,
            onMicClick = onMicClick,
            onStopRecording = onStopRecording,
            onPauseRecording = onPauseRecording,
            onResumeRecording = onResumeRecording,
            onCancelRecording = onCancelRecording,
            onDismissBanner = onDismissBanner,
            onRetry = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.32f)
        )
    }
}

// ---------------------------------------------------------------------------
// Avatar stage (WebView + SVG rig)
// ---------------------------------------------------------------------------
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AvatarStage(avatar: AvatarController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val html = remember(context) { buildRigHtml(context) }
    // Lightweight fallback behind the rig so the stage is never a blank frame while it loads.
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(180.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(InayaPeach.copy(alpha = 0.22f), InayaPeach.copy(alpha = 0.04f), Color.Transparent)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Inaya",
                color = Color.White.copy(alpha = 0.35f),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    databaseEnabled = false
                    allowFileAccess = true
                    allowContentAccess = false
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    builtInZoomControls = false
                    displayZoomControls = false
                    setSupportZoom(false)
                    textZoom = 100
                }
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onRigReady(mode: String, rigged: Boolean) {
                        post { avatar.onRigReady() }
                    }
                }, "InayaAndroid")
                avatar.attach(this)
                loadDataWithBaseURL("file:///android_asset/avatar/", html, "text/html", "UTF-8", null)
            }
        },
        update = { view -> avatar.attach(view) },
        onRelease = { view ->
            avatar.detach()
            runCatching { view.destroy() }
        }
    )
    }
}

private fun buildRigHtml(context: Context): String {
    val rig = context.assets.open("avatar/rig.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
    var svg = context.assets.open("avatar/inaya_avatar.svg").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val start = svg.indexOf("<svg")
    if (start > 0) svg = svg.substring(start)
    val end = svg.lastIndexOf("</svg>")
    if (end > 0) svg = svg.substring(0, end + 6)
    return rig.replace("__SVG__", svg)
}

// ---------------------------------------------------------------------------
// Overlay pieces
// ---------------------------------------------------------------------------
@Composable
private fun StatusPill(state: CallViewModel.UiState) {
    val dotColor = when (state.status) {
        CallViewModel.CallStatus.Online -> InayaSage
        CallViewModel.CallStatus.Thinking -> InayaPeach
        CallViewModel.CallStatus.Speaking -> InayaPeachSoft
        CallViewModel.CallStatus.Listening -> Color(0xFF7FD1E8)
    }
    val animated = state.status != CallViewModel.CallStatus.Online || state.listening
    val transition = rememberInfiniteTransition(label = "statusPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulse"
    )
    GlassSurface(shape = RoundedCornerShape(50)) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(if (animated) pulse else 1f)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    text = "Inaya · ${state.status.label}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 14.sp
                )
                val sub = state.provider
                if (!sub.isNullOrBlank()) {
                    Text(
                        text = sub,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        shape = CircleShape,
        onClick = onClick,
        modifier = Modifier.size(42.dp),
        background = if (highlighted) Color(0x99B3483A) else Color(0x66141010)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun GlassPill(onClick: () -> Unit, content: @Composable () -> Unit) {
    GlassSurface(shape = RoundedCornerShape(50), onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { content() }
    }
}

@Composable
private fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    background: Color = Color(0x66141010),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    var m = modifier
        .clip(shape)
        .background(background)
        .border(0.8.dp, Color.White.copy(alpha = 0.18f), shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Box(modifier = m, contentAlignment = Alignment.Center) { content() }
}

// ---------------------------------------------------------------------------
// Chat panel
// ---------------------------------------------------------------------------
@Composable
private fun ChatPanel(
    state: CallViewModel.UiState,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit = {},
    onClearDraft: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    onMicClick: () -> Unit,
    onStopRecording: () -> Unit = {},
    onPauseRecording: () -> Unit = {},
    onResumeRecording: () -> Unit = {},
    onCancelRecording: () -> Unit = {},
    onDismissBanner: () -> Unit,
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val renderable = state.messages.asReversed().filter { isRenderableMessage(it) }
    // Auto-scroll lock: follow new messages only while the user is at the bottom.
    val userAtBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }
    LaunchedEffect(renderable.size, state.thinking) {
        if (userAtBottom && (renderable.isNotEmpty() || state.thinking)) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        color = Color(0xF71A1413),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // drag handle
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.CenterHorizontally)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
            )
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.thinking) {
                    item(key = "typing") { TypingIndicator() }
                }
                items(items = renderable, key = { it.id }) { msg ->
                    MessageBubble(msg)
                }
                if (state.messages.isEmpty() && !state.thinking) {
                    item(key = "empty") { EmptyChatHint() }
                }
            }

            AnimatedVisibility(visible = !state.banner.isNullOrBlank()) {
                val banner = state.banner
                if (!banner.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF3A2A1E))
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = banner,
                            color = InayaPeachSoft,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.retryable) {
                            TextButton(onClick = onRetry, modifier = Modifier.padding(end = 2.dp)) {
                                Text("Retry", color = InayaPeachSoft, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = onDismissBanner, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = InayaPeachSoft, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (state.recording) {
                RecordingBar(
                    elapsedMs = state.recordingElapsedMs,
                    paused = state.recordingPaused,
                    onPause = onPauseRecording,
                    onResume = onResumeRecording,
                    onStop = onStopRecording,
                    onCancel = onCancelRecording
                )
            } else if (state.transcribing) {
                ProcessingBar(onCancel = onCancelRecording)
            }
            val overLimit = input.length > CallViewModel.MAX_MESSAGE_CHARS
            val nearLimit = input.length >= CallViewModel.MAX_MESSAGE_CHARS - 500
            if (nearLimit) {
                Text(
                    text = if (overLimit)
                        "Message is too long: ${input.length}/${CallViewModel.MAX_MESSAGE_CHARS}. Shorten it to send."
                    else "${input.length}/${CallViewModel.MAX_MESSAGE_CHARS} characters",
                    color = if (overLimit) com.soriful.inaya.ui.theme.InayaError else InayaOnSurfaceDim,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }
            InputRow(
                input = input,
                onInputChange = onInputChange,
                onSend = onSend,
                onAttach = onAttach,
                onClearDraft = onClearDraft,
                focusRequester = focusRequester,
                onMicClick = onMicClick,
                listening = state.listening,
                transcribing = state.transcribing,
                canSend = input.isNotBlank() && !state.thinking && !overLimit
            )
        }
    }
}

@Composable
private fun InputRow(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit = {},
    onClearDraft: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    onMicClick: () -> Unit,
    listening: Boolean,
    transcribing: Boolean,
    canSend: Boolean
) {
    val micBusy = listening || transcribing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (micBusy) Color(0xFFB33A3A) else Color(0x26FFFFFF))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(enabled = !micBusy, onClick = onMicClick),
            contentAlignment = Alignment.Center
        ) {
            if (micBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Voice input",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = onClearDraft, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear draft",
                                tint = InayaOnSurfaceDim,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onAttach, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "Attach text file",
                            tint = InayaOnSurfaceDim,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            },
            placeholder = {
                Text(
                    text = when {
                        transcribing -> "Transcribing…"
                        listening -> "Listening…"
                        else -> "Message Inaya… (বাংলা / English)"
                    },
                    color = InayaOnSurfaceDim.copy(alpha = 0.65f),
                    fontSize = 14.sp,
                    maxLines = 1
                )
            },
            maxLines = 4,
            shape = RoundedCornerShape(22.dp),
            textStyle = TextStyle(fontSize = 15.sp, color = InayaOnSurface, lineHeight = 20.sp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send
            ),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = InayaPeach.copy(alpha = 0.7f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                focusedContainerColor = Color(0x22FFFFFF),
                unfocusedContainerColor = Color(0x12FFFFFF),
                cursorColor = InayaPeach
            )
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier.size(46.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = InayaPeach,
                contentColor = Color(0xFF2B1606),
                disabledContainerColor = Color(0x22FFFFFF),
                disabledContentColor = Color.White.copy(alpha = 0.4f)
            )
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Send",
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MessageBubble(msg: MessageEntity) {
    if (!isRenderableMessage(msg)) return
    when (msg.role) {
        "user" -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = InayaPeach,
                contentColor = Color(0xFF2B1606),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp),
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = msg.content,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        "assistant" -> {
            val clipboard = LocalClipboardManager.current
            val context = LocalContext.current
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Surface(
                    color = InayaSurfaceHi,
                    contentColor = InayaOnSurface,
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 5.dp, bottomEnd = 18.dp),
                    modifier = Modifier.widthIn(max = 310.dp),
                    border = androidx.compose.foundation.BorderStroke(0.6.dp, Color.White.copy(alpha = 0.09f))
                ) {
                    Text(
                        text = msg.content,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(msg.content))
                        android.widget.Toast.makeText(context, "Reply copied", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy reply",
                        tint = InayaOnSurfaceDim,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        else -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "⚠ " + msg.content,
                color = com.soriful.inaya.ui.theme.InayaError,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RecordingBar(
    elapsedMs: Long,
    paused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onCancel: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF3A1E1E))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color(0xFFE87A7A), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (paused) "Recording paused" else "Recording",
                color = Color.White,
                fontSize = 13.sp
            )
            Text(
                text = formatElapsed(elapsedMs),
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 11.sp
            )
        }
        TextButton(onClick = if (paused) onResume else onPause) {
            Text(if (paused) "Resume" else "Pause", color = InayaPeachSoft, fontSize = 12.sp)
        }
        TextButton(onClick = onStop) { Text("Send", color = InayaPeachSoft, fontSize = 12.sp) }
        TextButton(onClick = onCancel) { Text("Cancel", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp) }
    }
}

@Composable
private fun ProcessingBar(onCancel: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF2A223A))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = InayaPeachSoft, strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text("Transcribing…", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text("Cancel", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp) }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}

@Composable
private fun TypingIndicator() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            color = InayaPeach,
            strokeWidth = 1.8.dp
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Thinking…",
            color = InayaOnSurfaceDim,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun EmptyChatHint() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Say hello to Inaya",
            color = InayaOnSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "বাংলায় বা English-এ লিখুন, অথবা মাইক চেপে কথা বলুন।\nAdd an API key in Settings to start chatting.",
            color = InayaOnSurfaceDim,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            lineHeight = 17.sp
        )
    }
}


private sealed interface AttachmentResult {
    data class Ok(val text: String) : AttachmentResult
    object Unsupported : AttachmentResult
    object TooLarge : AttachmentResult
    object Empty : AttachmentResult
    object Error : AttachmentResult
}

private const val MAX_ATTACHMENT_BYTES = 64 * 1024

/** Reads a small plain-text file from a system picker Uri. Rejects binary and oversized files. */
private fun readTextAttachment(context: Context, uri: Uri): AttachmentResult {
    return try {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.US)
        var name = ""
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0).orEmpty()
            }
        }
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        val textMime = mime.startsWith("text/") || mime == "application/json" || mime == "application/xml" || mime == "application/x-yaml"
        val textExt = ext in setOf("txt", "md", "markdown", "json", "csv", "log", "xml", "yaml", "yml", "ini")
        if (!textMime && !textExt) return AttachmentResult.Unsupported
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_ATTACHMENT_BYTES) return AttachmentResult.TooLarge
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: return AttachmentResult.Error
        // Binary files contain NUL bytes; plain text never does.
        if (bytes.any { it == 0.toByte() }) return AttachmentResult.Unsupported
        val text = bytes.toString(Charsets.UTF_8).trim()
        if (text.isEmpty()) return AttachmentResult.Empty
        AttachmentResult.Ok(text)
    } catch (_: Exception) {
        AttachmentResult.Error
    }
}

private fun isRenderableMessage(msg: com.soriful.inaya.data.db.MessageEntity): Boolean {
    val content = msg.content.trim()
    if (content.isEmpty()) return false
    val lower = content.lowercase()
    if (lower == "null" || lower == "undefined" || lower == "none") return false
    if (content.startsWith("{") && content.endsWith("}")) {
        // drop empty JSON object strings
        if (content == "{}" || content == "null" ) return false
    }
    if (content.startsWith("[") && content.endsWith("]")) {
        if (content == "[]" ) return false
    }
    return true
}
