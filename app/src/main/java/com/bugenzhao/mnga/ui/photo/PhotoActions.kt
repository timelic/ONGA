package com.bugenzhao.mnga.ui.photo

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import com.bugenzhao.mnga.ui.chrome.AppToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import java.io.File
import java.net.URL
import java.security.MessageDigest

private val photoScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
private data class Photo(val bytes: ByteArray, val extension: String, val mime: String)

private fun loadPhoto(context: Context, url: String): Photo {
    val snapshot = SingletonImageLoader.get(context).diskCache?.openSnapshot(url)
    val bytes = snapshot?.use { FileSystem.SYSTEM.read(it.data) { readByteArray() } }
        ?: (URL(url).openConnection() as java.net.HttpURLConnection).run {
            connectTimeout = 15000
            readTimeout = 30000
            try { inputStream.use { it.readBytes() } } finally { disconnect() }
        }
    val type = when {
        bytes.size >= 6 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
        bytes.size >= 8 && bytes.sliceArray(0..7).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)) -> "png"
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte() -> "jpg"
        else -> URL(url).path.substringAfterLast('.', "jpg").lowercase().let { if (it in listOf("gif", "png", "webp", "jpg", "jpeg")) it else "jpg" }
    }
    return Photo(bytes, type, if (type == "jpg" || type == "jpeg") "image/jpeg" else "image/$type")
}

private fun filename(url: String, extension: String): String =
    MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".$extension"

fun savePhotoToGallery(context: Context, url: String) {
    val app = context.applicationContext
    photoScope.launch {
        val success = runCatching { withContext(Dispatchers.IO) {
            val photo = loadPhoto(app, url)
            val resolver = app.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename(url, photo.extension))
                put(MediaStore.Images.Media.MIME_TYPE, photo.mime)
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/NGA")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "NGA")
                    check(directory.isDirectory || directory.mkdirs())
                    put(MediaStore.Images.Media.DATA, File(directory, filename(url, photo.extension)).absolutePath)
                }
            }
            val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { it.write(photo.bytes) }
                if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { resolver.delete(uri, null, null); throw e }
        } }.isSuccess
        AppToast.post(if (success) "已保存到相册" else "保存图片失败")
    }
}

fun sharePhoto(context: Context, url: String) {
    AppToast.post("正在准备分享…")
    photoScope.launch {
        runCatching {
            val (file, mime) = withContext(Dispatchers.IO) {
                val photo = loadPhoto(context.applicationContext, url)
                val directory = File(context.cacheDir, "shared_images").apply { mkdirs() }
                File(directory, filename(url, photo.extension)).apply { writeBytes(photo.bytes) } to photo.mime
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val chooser = Intent.createChooser(send, null).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure { AppToast.post("分享图片失败") }
    }
}

fun copyPhotoLink(context: Context, url: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("图片链接", url))
    AppToast.post("已复制图片链接")
}
