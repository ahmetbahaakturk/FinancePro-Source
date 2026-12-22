package com.finanstakip.app.ui

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.Attachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AttachmentImage(attachment: Attachment, resolveUri: (Attachment) -> Uri?) {
    if (!attachment.mimeType.startsWith("image/")) return
    val resolver = LocalContext.current.contentResolver
    val bitmap by produceState<ImageBitmap?>(null, attachment) {
        value = withContext(Dispatchers.IO) {
            loadPreview { resolveUri(attachment)?.let { ImageDecoder.createSource(resolver, it) } }
        }
    }
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = attachment.name,
            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
            contentScale = ContentScale.Fit,
        )
    }
}

private fun loadPreview(source: () -> ImageDecoder.Source?): ImageBitmap? = runCatching {
    val image = source() ?: return null
    ImageDecoder.decodeBitmap(image) { decoder, info, _ ->
        // The full-size file stays on disk. Bound decoding memory even for camera-size photos.
        val longestSide = maxOf(info.size.width, info.size.height)
        if (longestSide > 512) {
            val scale = 512f / longestSide
            decoder.setTargetSize(
                (info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1),
            )
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.asImageBitmap()
}.getOrNull()
