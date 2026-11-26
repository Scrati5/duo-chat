package com.duochat.app.ui.chat

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duochat.app.AppContainer
import com.duochat.app.data.AppSettings
import com.duochat.app.data.Message
import com.duochat.app.data.chatIdFor
import com.duochat.app.ui.components.Avatar
import com.duochat.app.ui.photo.PhotoEditor
import com.duochat.app.ui.theme.fontFamilyFor
import com.duochat.app.ui.theme.isDarkTheme
import com.duochat.app.ui.theme.wallpaperBrush
import com.duochat.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

@Composable
fun ChatScreen(
    container: AppContainer,
    settings: AppSettings,
    myUid: String,
    otherUid: String,
    onBack: () -> Unit,
) {
    var editingUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var encoding by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val chatId = remember(myUid, otherUid) { chatIdFor(myUid, otherUid) }
    val repo = container.chats

    fun sendPhoto(bmp: Bitmap, caption: String) {
        encoding = true
        scope.launch {
            try {
                val data = withContext(Dispatchers.Default) { ImageUtils.encodeForFirestore(bmp, settings.imageQuality) }
                encoding = false
                repo.sendMessage(chatId, myUid, caption, data)
            } catch (e: Exception) {
                encoding = false
                snackbar.showSnackbar("Couldn't send photo: ${e.message}")
            }
        }
    }

    val editing = editingUri
    if (editing != null) {
        PhotoEditor(
            uri = editing,
            onCancel = { editingUri = null },
            onSend = { bmp, caption ->
                editingUri = null
                sendPhoto(bmp, caption)
            },
        )
    } else {
        ChatContent(
            container = container,
            settings = settings,
            myUid = myUid,
            otherUid = otherUid,
            chatId = chatId,
            encoding = encoding,
            snackbar = snackbar,
            onBack = onBack,
            onPickedPhoto = { editingUri = it },
            onCameraUri = { cameraUri = it },
            cameraUri = { cameraUri },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatContent(
    container: AppContainer,
    settings: AppSettings,
    myUid: String,
    otherUid: String,
    chatId: String,
    encoding: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onPickedPhoto: (Uri) -> Unit,
    onCameraUri: (Uri) -> Unit,
    cameraUri: () -> Uri?,
) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val repo = container.chats
    val otherFlow = remember(otherUid) { repo.user(otherUid) }
    val messagesFlow = remember(chatId) { repo.messages(chatId) }
    val other by otherFlow.collectAsStateWithLifecycle(initialValue = null)
    val messages by messagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var input by rememberSaveable { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<Message?>(null) }
    var viewing by remember { mutableStateOf<Message?>(null) }
    val listState = rememberLazyListState()
    val dark = isDarkTheme(settings)
    val brush = wallpaperBrush(settings.wallpaper, dark)

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPickedPhoto(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri()
        if (ok && uri != null) onPickedPhoto(uri)
    }

    fun sendText() {
        val text = input.trim()
        if (text.isEmpty()) return
        input = ""
        scope.launch {
            try {
                repo.sendMessage(chatId, myUid, text, null)
            } catch (e: Exception) {
                snackbar.showSnackbar("Couldn't send: ${e.message}")
            }
        }
    }

    val reversed = remember(messages) { messages.asReversed() }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                title = {
                    val o = other
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(name = o?.displayName ?: "", color = o?.avatarColor ?: 0xFF9E9E9E, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(o?.displayName ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            if (encoding) LinearProgressIndicator(Modifier.fillMaxWidth())
            val listModifier = Modifier.weight(1f).fillMaxWidth()
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = if (brush != null) listModifier.background(brush) else listModifier,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(reversed, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        mine = msg.senderId == myUid,
                        settings = settings,
                        onLongPress = { actionTarget = msg },
                        onImageClick = { viewing = msg },
                    )
                }
            }
            InputBar(
                value = input,
                onValueChange = { input = it },
                enterToSend = settings.enterToSend,
                onSend = { sendText() },
                onGallery = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onCamera = {
                    val uri = ImageUtils.newCameraUri(ctx)
                    onCameraUri(uri)
                    takePhoto.launch(uri)
                },
            )
        }
    }

    actionTarget?.let { target ->
        val mine = target.senderId == myUid
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text("Message") },
            text = { Text(if (target.text.isNotBlank()) target.text else "Photo", maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                Row {
                    if (target.text.isNotBlank()) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(target.text))
                            actionTarget = null
                        }) { Text("Copy") }
                    }
                    if (mine) {
                        TextButton(onClick = {
                            actionTarget = null
                            scope.launch {
                                try {
                                    repo.deleteMessage(chatId, target.id)
                                } catch (e: Exception) {
                                    snackbar.showSnackbar("Couldn't delete: ${e.message}")
                                }
                            }
                        }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { actionTarget = null }) { Text("Cancel") } },
        )
    }

    viewing?.let { msg ->
        ImageViewer(message = msg, onDismiss = { viewing = null }, onSave = { bmp ->
            val ok = ImageUtils.saveToGallery(ctx, bmp)
            Toast.makeText(ctx, if (ok) "Saved to Pictures/Duo" else "Couldn't save", Toast.LENGTH_SHORT).show()
        })
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    enterToSend: Boolean,
    onSend: () -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onGallery) { Icon(Icons.Outlined.Image, contentDescription = "Send a photo") }
            IconButton(onClick = onCamera) { Icon(Icons.Outlined.PhotoCamera, contentDescription = "Take a photo") }
            TextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text("Message") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                singleLine = enterToSend,
                maxLines = if (enterToSend) 1 else 5,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default,
                ),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.width(6.dp))
            FilledIconButton(onClick = onSend, enabled = value.isNotBlank(), modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    mine: Boolean,
    settings: AppSettings,
    onLongPress: () -> Unit,
    onImageClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val r = settings.bubbleRadius.dp
    val small = 4.dp
    val shape = if (mine) RoundedCornerShape(r, r, small, r) else RoundedCornerShape(r, r, r, small)
    val bubbleColor = Color(if (mine) settings.myBubble else settings.theirBubble)
    val textColor = Color(if (mine) settings.myText else settings.theirText)
    val fontFamily = fontFamilyFor(settings.fontFamily)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Surface(
                color = bubbleColor,
                shape = shape,
                modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress),
            ) {
                Column {
                    val data = message.imageData
                    if (data != null) {
                        val bmp by produceState<Bitmap?>(initialValue = null, message.id) {
                            value = withContext(Dispatchers.Default) { ImageUtils.decodeCached(message.id, data) }
                        }
                        val b = bmp
                        val ratio = if (b != null && b.height > 0) (b.width.toFloat() / b.height).coerceIn(0.5f, 2f) else 1f
                        Box(
                            Modifier
                                .padding(4.dp)
                                .width(240.dp)
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape((settings.bubbleRadius - 4).coerceAtLeast(2).dp))
                                .background(Color.Black.copy(alpha = 0.1f))
                                .combinedClickable(onClick = onImageClick, onLongClick = onLongPress),
                        ) {
                            if (b != null) {
                                Image(
                                    bitmap = b.asImageBitmap(),
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                    if (message.text.isNotBlank()) {
                        Text(
                            text = message.text,
                            color = textColor,
                            fontFamily = fontFamily,
                            fontSize = (16f * settings.fontScale).sp,
                            lineHeight = (21f * settings.fontScale).sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            if (settings.showTimestamps || message.pending) {
                val time = DateFormat.getTimeFormat(ctx).format(Date(message.createdAt))
                Text(
                    text = if (message.pending) "Sending…" else time,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ImageViewer(message: Message, onDismiss: () -> Unit, onSave: (Bitmap) -> Unit) {
    val bmp = remember(message.id) { message.imageData?.let { ImageUtils.decodeCached(message.id, it) } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss)
                .safeDrawingPadding(),
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                if (bmp != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    IconButton(onClick = { onSave(bmp) }) {
                        Icon(Icons.Default.Download, contentDescription = "Save", tint = Color.White)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}
