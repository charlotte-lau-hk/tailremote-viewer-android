package com.tailremote.viewer.viewer

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.tailremote.viewer.data.TailscaleUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object DownloadHelper {

    suspend fun downloadTailscaleUrl(
        context: Context,
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = android.net.Uri.parse(url)
            if (!TailscaleUrlValidator.isAllowedTailscaleUri(uri)) {
                throw SecurityException("Blocked download from non-Tailscale host.")
            }

            val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val safeName = sanitizeFilename(guessedName)
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 30_000
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                saveBytesToDownloads(context, safeName, resolvedMime, bytes)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun saveBase64ToDownloads(
        context: Context,
        rawFilename: String,
        mimeType: String?,
        base64Data: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase64 = base64Data.substringAfter("base64,", base64Data).trim()
            val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            val safeName = sanitizeFilename(rawFilename.ifBlank { "tailremote-file" })
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            saveBytesToDownloads(context, safeName, resolvedMime, bytes)
        }
    }

    private fun saveBytesToDownloads(
        context: Context,
        filename: String,
        mimeType: String,
        bytes: ByteArray
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Downloads.")
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("Could not write to Downloads.")
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
            } catch (e: Exception) {
                resolver.delete(itemUri, null, null)
                throw e
            }
            return filename
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            var target = File(dir, filename)
            var suffix = 1
            val base = filename.substringBeforeLast('.', filename)
            val ext = filename.substringAfterLast('.', "").let { if (it.isNotEmpty() && it != filename) ".$it" else "" }
            while (target.exists()) {
                target = File(dir, "${base}_${suffix++}$ext")
            }
            FileOutputStream(target).use { it.write(bytes) }
            return target.name
        }
    }

    private fun sanitizeFilename(raw: String): String {
        val cleaned = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
        return cleaned.ifBlank { "tailremote-download" }
    }
}
