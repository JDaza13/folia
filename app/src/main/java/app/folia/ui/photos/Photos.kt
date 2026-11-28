package app.folia.ui.photos

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import app.folia.R
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/** App services Compose code needs directly (images, background-lock control). */
val LocalPhotoStore = staticCompositionLocalOf<PhotoStore> { error("PhotoStore not provided") }
val LocalSessionManager = staticCompositionLocalOf<SessionManager> { error("SessionManager not provided") }

@Composable
fun ProvideAppServices(photos: PhotoStore, session: SessionManager, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPhotoStore provides photos, LocalSessionManager provides session, content = content)

/** Decrypts [fileName] into memory and shows it; a soft placeholder while loading. */
@Composable
fun EncryptedImage(
    fileName: String,
    modifier: Modifier = Modifier,
    maxEdge: Int = 512,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    placeholder: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val store = LocalPhotoStore.current
    var bitmap by remember(fileName, maxEdge) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(fileName, maxEdge) { bitmap = store.load(fileName, maxEdge) }
    Box(modifier.background(placeholder), contentAlignment = Alignment.Center) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Where new photos come from: the in-app camera (CameraX, nothing is written to the public
 * gallery) or the system photo picker. The picker is another app's screen, so the
 * background auto-lock is paused while it is open.
 */
@Stable
class PhotoSources internal constructor(
    private val onTake: () -> Unit,
    private val onPick: () -> Unit,
) {
    fun takePhoto() = onTake()
    fun pickImage() = onPick()
}

@Composable
fun rememberPhotoSources(
    onCaptured: (bitmap: Bitmap, rotationDegrees: Int) -> Unit,
    onPicked: (List<Uri>) -> Unit,
    multiple: Boolean = true,
): PhotoSources {
    val context = LocalContext.current
    val session = LocalSessionManager.current
    val scope = rememberCoroutineScope()
    var cameraOpen by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }

    val finish = { pending?.complete(Unit); pending = null }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PICK)) { uris ->
        finish(); if (uris.isNotEmpty()) onPicked(uris)
    }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        finish(); if (uri != null) onPicked(listOf(uri))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        finish(); if (granted) cameraOpen = true
    }

    /** Runs [launch] with the background lock paused until its result comes back. */
    fun outside(launch: () -> Unit) {
        val done = CompletableDeferred<Unit>().also { pending = it }
        scope.launch { session.withoutBackgroundLock { launch(); done.await() } }
    }

    if (cameraOpen) {
        CameraDialog(
            onCaptured = { bmp, rotation -> cameraOpen = false; onCaptured(bmp, rotation) },
            onDismiss = { cameraOpen = false },
        )
    }

    return remember(multiple) {
        PhotoSources(
            onTake = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    cameraOpen = true
                } else {
                    outside { permission.launch(Manifest.permission.CAMERA) }
                }
            },
            onPick = {
                val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                outside { if (multiple) pickMany.launch(request) else pickOne.launch(request) }
            },
        )
    }
}

/** Full-screen in-app camera. Inherits FLAG_SECURE from the activity window. */
@Composable
private fun CameraDialog(onCaptured: (Bitmap, Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val capture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val shutterLabel = stringResource(R.string.photo_shutter)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).also { view ->
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener({
                            runCatching {
                                val provider = future.get()
                                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                            }.onFailure { failed = true }
                        }, ContextCompat.getMainExecutor(ctx))
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            DisposableEffect(Unit) {
                onDispose { runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() } }
            }
            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                modifier = Modifier.safeDrawingPadding().padding(8.dp),
            ) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close)) }
            if (failed) {
                Text(
                    stringResource(R.string.photo_camera_unavailable),
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 32.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    IconButton(
                        onClick = {
                            busy = true
                            capture.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val rotation = image.imageInfo.rotationDegrees
                                        val bitmap = image.toBitmap()
                                        image.close()
                                        onCaptured(bitmap, rotation)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        busy = false
                                    }
                                },
                            )
                        },
                        enabled = !failed,
                        modifier = Modifier
                            .semantics { contentDescription = shutterLabel }
                            .size(76.dp)
                            .border(4.dp, Color.White, CircleShape)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                    ) {}
                }
            }
        }
    }
}

/** Full-screen photo with an optional action (e.g. "View session"). */
@Composable
fun PhotoViewer(fileName: String, caption: String?, actionLabel: String?, onAction: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 8.dp),
            ) {
                IconButton(onClick = onDismiss, colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
                Text(
                    caption.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                if (actionLabel != null) {
                    TextButton(onClick = onAction) { Text(actionLabel, color = Color.White) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EncryptedImage(
                    fileName,
                    maxEdge = 2000,
                    contentScale = ContentScale.Fit,
                    placeholder = Color.Black,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Shown while a just-taken or picked photo is being encrypted and saved. */
@Composable
fun SavingPhotosIndicator(count: Int) {
    if (count <= 0) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.photo_saving), style = MaterialTheme.typography.bodySmall)
    }
}

private const val MAX_PICK = 10

