package com.example

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Locale

data class FileInfo(val name: String, val mime: String, val size: Long)

fun fileInfo(ctx: Context, uri: Uri): FileInfo {
    val defaultName = ctx.getString(R.string.file_default_name)
    var name = defaultName
    var size = -1L
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0) name = c.getString(i) ?: defaultName
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
        }
    }
    return FileInfo(name, ctx.contentResolver.getType(uri) ?: ctx.getString(R.string.file_unknown_type), size)
}

fun humanSize(ctx: Context, b: Long): String = when {
    b < 0 -> ctx.getString(R.string.file_unknown_size)
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "${b / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
}

fun typeLabel(ctx: Context, mime: String, name: String): String = when {
    mime.startsWith("image/") -> ctx.getString(R.string.file_type_photo)
    mime == "application/pdf" -> ctx.getString(R.string.file_type_pdf)
    mime.contains("word") -> ctx.getString(R.string.file_type_word)
    mime.contains("presentation") || mime.contains("powerpoint") -> ctx.getString(R.string.file_type_presentation)
    mime.startsWith("text/") -> ctx.getString(R.string.file_type_text)
    else -> name.substringAfterLast('.', ctx.getString(R.string.file_type_generic)).uppercase(Locale.getDefault())
}

/** Text explaining why the file cannot be uploaded, or null when it is fine. */
fun fileProblem(ctx: Context, info: FileInfo): String? = when {
    info.size > 25_000_000 -> ctx.getString(R.string.err_file_too_large)
    !info.mime.startsWith("image/") && info.size > 700_000 ->
        ctx.getString(R.string.err_file_too_big_detail, humanSize(ctx, info.size))
    else -> null
}

fun fileIcon(mime: String, name: String): ImageVector = when {
    mime.startsWith("image/") -> Icons.Outlined.Image
    mime == "application/pdf" || name.endsWith(".pdf", true) -> Icons.Outlined.PictureAsPdf
    mime.contains("word") -> Icons.Outlined.Description
    mime.contains("presentation") || mime.contains("powerpoint") -> Icons.Outlined.Slideshow
    else -> Icons.Outlined.AttachFile
}

fun fileIconDescription(ctx: Context, mime: String, name: String): String = when {
    mime.startsWith("image/") -> ctx.getString(R.string.file_desc_image)
    mime == "application/pdf" || name.endsWith(".pdf", true) -> ctx.getString(R.string.file_desc_pdf)
    mime.contains("word") -> ctx.getString(R.string.file_desc_doc)
    mime.contains("presentation") || mime.contains("powerpoint") -> ctx.getString(R.string.file_desc_ppt)
    else -> ctx.getString(R.string.file_desc_generic)
}
