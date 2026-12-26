package com.happen.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.happen.app.R
import com.happen.app.data.ErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

private const val LONGEST_EDGE = 1568
/** Small print needs more. Newer Claude models read up to this size, others shrink the photo themselves. */
const val LABEL_EDGE = 2576
const val LABEL_PHOTOS = 4

private suspend fun loadPhoto(context: Context, uri: Uri, longestEdge: Int): Bitmap? = withContext(Dispatchers.IO) {
    try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > longestEdge) decoder.setTargetSize((info.size.width * longestEdge / longest).coerceAtLeast(1), (info.size.height * longestEdge / longest).coerceAtLeast(1))
        }
    } catch (e: IOException) { ErrorLog.add("photo.open", e); null } catch (e: SecurityException) { ErrorLog.add("photo.open", e); null }
}

/** Re-encoding also drops the location and other details stored in the original photo. */
fun Bitmap.toJpegBase64(): String =
    Base64.encodeToString(ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray(), Base64.NO_WRAP)

class PhotoInput(val photos: List<Bitmap>, val loading: Boolean, val full: Boolean, val take: () -> Unit, val choose: () -> Unit, val remove: (Int) -> Unit) {
    val photo get() = photos.firstOrNull()
}

private class Shown(val uri: Uri, val bitmap: Bitmap)
private val uriSaver = listSaver<List<Uri>, String>({ uris -> uris.map(Uri::toString) }, { it.map(String::toUri) })

/** With a [limit] of one, a new photo replaces the last. With [keep], the photos stay while another screen is open for a moment. */
@Composable
fun rememberPhotoInput(vm: HappenViewModel, limit: Int = 1, longestEdge: Int = LONGEST_EDGE, keep: () -> Boolean = { false }): PhotoInput {
    val context = LocalContext.current
    var uris by rememberSaveable(stateSaver = uriSaver) { mutableStateOf(emptyList()) }
    var shown by remember { mutableStateOf(emptyList<Shown>()) }
    var loading by remember { mutableStateOf(false) }
    val folder = remember { File(context.cacheDir, "photos").apply { mkdirs() } }
    var shot by rememberSaveable { mutableIntStateOf(0) }
    fun cameraUri() = FileProvider.getUriForFile(context, "${context.packageName}.files", File(folder, "$shot.jpg"))
    fun add(new: List<Uri>) { uris = if (limit == 1) new.take(1) else (uris + new).distinct().take(limit) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) add(listOf(cameraUri())) }
    val picker = if (limit == 1) rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) add(listOf(it)) }
    else rememberLauncherForActivityResult(PickMultipleVisualMedia(limit)) { add(it) }
    LaunchedEffect(uris) {
        loading = true
        val loaded = uris.mapNotNull { uri -> shown.find { it.uri == uri } ?: loadPhoto(context, uri, longestEdge)?.let { Shown(uri, it) } }
        shown = loaded
        loading = false
        if (loaded.size < uris.size) { vm.estimateMessage.value = R.string.photo_failed; uris = loaded.map { it.uri } }
    }
    // The originals show where and when they were taken, so they go as soon as this screen is left. Rotating keeps them.
    val lifecycle = LocalActivity.current.let { it as LifecycleOwner }.lifecycle
    DisposableEffect(Unit) { onDispose { if (!keep() && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) folder.listFiles()?.forEach { it.delete() } } }
    fun take() = try { shot++; camera.launch(cameraUri()) } catch (e: ActivityNotFoundException) { // some tablets have no camera app
        ErrorLog.add("photo.camera", e)
        vm.estimateMessage.value = R.string.no_camera
    }
    val photos = shown.filter { it.uri in uris }
    return PhotoInput(photos.map { it.bitmap }, loading, uris.size >= limit, ::take, { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, { i -> uris = uris - photos[i].uri })
}

@Composable
private fun PhotoButtons(input: PhotoInput) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    OutlinedButton(input.take) { Text(stringResource(R.string.take_photo)) }
    OutlinedButton(input.choose) { Text(stringResource(R.string.choose_photo)) }
}

@Composable
fun PhotoChoice(input: PhotoInput, description: String) {
    PhotoButtons(input)
    input.photo?.let { Image(it.asImageBitmap(), description, Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop) }
}

/** Small pictures side by side, each with its own button to remove it. */
@Composable
fun PhotoStrip(input: PhotoInput) {
    if (!input.full) PhotoButtons(input)
    if (input.photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        input.photos.forEachIndexed { i, photo ->
            val name = stringResource(R.string.label_photo, i + 1)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(photo.asImageBitmap(), name, Modifier.size(112.dp, 140.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
                IconButton({ input.remove(i) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove, name)) }
            }
        }
    }
}
