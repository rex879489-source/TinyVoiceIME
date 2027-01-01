package com.tinyasrlive

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Keeps a zip of a downloaded pack in Download/TinyVoiceIME, which stays after an uninstall. */
internal object ModelBackup {
    fun save(context: Context, pack: Pack) {
        if (Build.VERSION.SDK_INT < 29) return
        val resolver = context.contentResolver
        val message = try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "${pack.name}.zip")
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TinyVoiceIME")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            try {
                ZipOutputStream(requireNotNull(resolver.openOutputStream(uri))).use { zip ->
                    zip.setLevel(Deflater.NO_COMPRESSION)
                    for (file in pack.sizes.keys) {
                        val source = File(Models.root(context), "${pack.name}/$file")
                        if (!source.exists()) continue
                        zip.putNextEntry(ZipEntry("${pack.name}/$file"))
                        source.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            "Saved a copy in Download/TinyVoiceIME."
        } catch (e: Exception) {
            "The model is ready, but no copy was saved: ${e.message}"
        }
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }
}
