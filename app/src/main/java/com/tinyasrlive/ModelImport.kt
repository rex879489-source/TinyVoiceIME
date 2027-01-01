package com.tinyasrlive

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Copies model files that are already on the phone to where the app looks for them. */
internal object ModelImport {
    /** A browser names a second config.json "config (1).json". */
    private val COPY = Regex(""" \(\d+\)(?=\.)""")

    /** The files of this pack that are still not here. */
    fun missing(root: File, pack: Pack, gpu: Boolean) = pack.sizes.filter { (file, size) ->
        file != (if (gpu) Models.CPU else Models.GPU) && File(root, "${pack.name}/$file").length() != size
    }.keys.toList()

    /** Takes each picked file whose name and size fit this pack. */
    fun copy(context: Context, pack: Pack, picked: List<Uri>, stop: () -> Boolean, progress: (String) -> Unit) {
        val root = Models.root(context)
        for (uri in picked) {
            if (stop()) return
            val file = name(context, uri)?.replace(COPY, "") ?: continue
            val size = pack.sizes[file] ?: continue
            val target = File(root, "${pack.name}/$file")
            target.parentFile!!.mkdirs()
            // Not ".part": that name belongs to a download that can go on later.
            val temp = File("$target.import")
            progress(file)
            try {
                requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not open $file." }.use { input ->
                    temp.outputStream().use { out ->
                        val block = ByteArray(65536)
                        while (!stop()) {
                            val n = input.read(block)
                            if (n < 0) break
                            out.write(block, 0, n)
                        }
                    }
                }
                if (!stop() && temp.length() == size) check(temp.renameTo(target)) { "Could not save $file." }
            } finally {
                temp.delete()
            }
        }
    }

    private fun name(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
}
