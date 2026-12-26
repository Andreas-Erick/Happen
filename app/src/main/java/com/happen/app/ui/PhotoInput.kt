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
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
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

private suspend fun loadPhoto(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > LONGEST_EDGE) decoder.setTargetSize((info.size.width * LONGEST_EDGE / longest).coerceAtLeast(1), (info.size.height * LONGEST_EDGE / longest).coerceAtLeast(1))
        }
    } catch (e: IOException) { ErrorLog.add("photo.open", e); null } catch (e: SecurityException) { ErrorLog.add("photo.open", e); null }
}

/** Re-encoding also drops the location and other details stored in the original photo. */
fun Bitmap.toJpegBase64(): String =
    Base64.encodeToString(ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray(), Base64.NO_WRAP)

class PhotoInput(val photo: Bitmap?, val loading: Boolean, val take: () -> Unit, val choose: () -> Unit)

/** With [keep], the photo stays while another screen is open for a moment. */
@Composable
fun rememberPhotoInput(vm: HappenViewModel, keep: () -> Boolean = { false }): PhotoInput {
    val context = LocalContext.current
    var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    val cameraFile = remember { File(context.cacheDir, "photos").apply { mkdirs() }.let { File(it, "meal.jpg") } }
    val cameraUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.files", cameraFile) }
    var shot by rememberSaveable { mutableIntStateOf(0) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok -> if (ok) { photoUri = cameraUri; shot++ } }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) photoUri = it }
    LaunchedEffect(photoUri, shot) {
        photo = null; loading = true
        photo = photoUri?.let { uri -> loadPhoto(context, uri).also { if (it == null) vm.estimateMessage.value = R.string.photo_failed } }
        loading = false
    }
    // The original shows where and when it was taken, so it goes as soon as this screen is left. Rotating keeps it.
    val lifecycle = LocalActivity.current.let { it as LifecycleOwner }.lifecycle
    DisposableEffect(Unit) { onDispose { if (!keep() && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) cameraFile.delete() } }
    fun take() = try { camera.launch(cameraUri) } catch (e: ActivityNotFoundException) { // some tablets have no camera app
        ErrorLog.add("photo.camera", e)
        vm.estimateMessage.value = R.string.no_camera
    }
    return PhotoInput(photo, loading, ::take, { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) })
}

@Composable
fun PhotoChoice(input: PhotoInput, description: String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(input.take) { Text(stringResource(R.string.take_photo)) }
        OutlinedButton(input.choose) { Text(stringResource(R.string.choose_photo)) }
    }
    input.photo?.let { Image(it.asImageBitmap(), description, Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop) }
}
