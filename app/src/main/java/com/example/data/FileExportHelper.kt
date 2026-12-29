package com.example.data

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportedFile(
  val displayName: String,
  val uri: Uri,
  val mimeType: String,
  val locationLabel: String,
)

object FileExportHelper {
  private const val MAX_BASE64_LENGTH = 70_000_000 // ~50 MB decoded safeguard

  fun sanitizeFilename(rawName: String): String {
    val baseName = rawName.substringAfterLast('/').substringAfterLast('\\')
    val cleaned =
      baseName
        .replace(Regex("[\\u0000-\\u001F\\u007F:*?\"<>|]"), "_")
        .trim()
        .trimStart('.')
    return if (cleaned.isEmpty()) "export_${System.currentTimeMillis()}" else cleaned
  }

  fun resolveMimeType(filename: String, providedMime: String): String {
    val trimmed = providedMime.trim()
    if (trimmed.isNotEmpty() && trimmed != "application/octet-stream") return trimmed
    val ext = filename.substringAfterLast('.', "").lowercase()
    return when (ext) {
      "json" -> "application/json"
      "doc" -> "application/msword"
      "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      "pdf" -> "application/pdf"
      "txt" -> "text/plain"
      else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
  }

  suspend fun saveBase64File(
    context: Context,
    rawFilename: String,
    base64Data: String,
    rawMimeType: String,
  ): Result<ExportedFile> =
    withContext(Dispatchers.IO) {
      runCatching {
        require(base64Data.length <= MAX_BASE64_LENGTH) { "Export file exceeds safe size limit" }
        val filename = sanitizeFilename(rawFilename)
        val mimeType = resolveMimeType(filename, rawMimeType)
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val resolver = context.contentResolver
          val values =
            ContentValues().apply {
              put(MediaStore.Downloads.DISPLAY_NAME, filename)
              put(MediaStore.Downloads.MIME_TYPE, mimeType)
              put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
              put(MediaStore.Downloads.IS_PENDING, 1)
            }
          val uri =
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
              ?: error("Unable to create Downloads entry")
          try {
            resolver.openOutputStream(uri)?.use { stream -> stream.write(bytes) }
              ?: error("Unable to open output stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
          } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
          }
          ExportedFile(
            displayName = filename,
            uri = uri,
            mimeType = mimeType,
            locationLabel = "Downloads/$filename",
          )
        } else {
          val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
          val target = File(exportDir, filename)
          target.writeBytes(bytes)
          val uri =
            FileProvider.getUriForFile(
              context,
              "${context.packageName}.fileprovider",
              target,
            )
          ExportedFile(
            displayName = filename,
            uri = uri,
            mimeType = mimeType,
            locationLabel = filename,
          )
        }
      }
    }

  fun openFile(context: Context, file: ExportedFile): Boolean {
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(file.uri, file.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return try {
      context.startActivity(Intent.createChooser(intent, file.displayName))
      true
    } catch (_: ActivityNotFoundException) {
      false
    }
  }

  fun shareFile(context: Context, file: ExportedFile, chooserTitle: String): Boolean {
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = file.mimeType
        putExtra(Intent.EXTRA_STREAM, file.uri)
        putExtra(Intent.EXTRA_TITLE, file.displayName)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return try {
      context.startActivity(Intent.createChooser(intent, chooserTitle))
      true
    } catch (_: ActivityNotFoundException) {
      false
    }
  }
}
