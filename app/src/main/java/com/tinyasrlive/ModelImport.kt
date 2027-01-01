package com.tinyasrlive

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Copies model files that are already on the phone to where the app looks for them. */
internal object ModelImport {
    /** A browser names a second config.json "config (1).json". */
    private val COPY = Regex(""" \(\d+\)(?=\.)""")

    /** The files of this pack that are still not here. */
    fun missing(root: File, pack: Pack, gpu: Boolean) = pack.sizes.filter { (file, size) ->
        file != (if (gpu) Models.CPU else Models.GPU) && File(root, "${pack.name}/$file").length() != size
    }.keys.toList()

    /** Takes the files of this pack from the picked files and zips. */
    fun copy(context: Context, pack: Pack, picked: List<Uri>, stop: () -> Boolean, progress: (String) -> Unit) {
        val root = Models.root(context)
        val others = Models.languages(context).map { it.pack.name }.toSet() - pack.name
        for (uri in picked) {
            if (stop()) return
            try {
                val name = name(context, uri) ?: continue
                requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not open $name." }.use { input ->
                    if (name.endsWith(".zip", true)) {
                        val zip = ZipInputStream(input.buffered())
                        while (!stop()) {
                            val entry = zip.nextEntry ?: break
                            val path = entry.name.split('/')
                            // Packs share file names and sizes, so leave another pack's folder alone.
                            if (path.getOrNull(path.size - 2) in others) continue
                            save(root, pack, path.last(), zip, stop, progress)
                        }
                    } else save(root, pack, name, input, stop, progress)
                }
            } catch (e: SecurityException) {
                error("Android blocked this shortcut. In the file picker, open the menu, choose your phone's name, then the Download folder, and pick again.")
            }
        }
    }

    private fun save(root: File, pack: Pack, name: String, input: InputStream, stop: () -> Boolean, progress: (String) -> Unit) {
        val file = name.replace(COPY, "")
        val size = pack.sizes[file] ?: return
        val target = File(root, "${pack.name}/$file")
        target.parentFile!!.mkdirs()
        // Not ".part": that name belongs to a download that can go on later.
        val temp = File("$target.import")
        progress(file)
        try {
            temp.outputStream().use { out ->
                val block = ByteArray(65536)
                while (!stop()) {
                    val n = input.read(block)
                    if (n < 0) break
                    out.write(block, 0, n)
                }
            }
            if (!stop() && temp.length() == size) check(temp.renameTo(target)) { "Could not save $file." }
        } finally {
            temp.delete()
        }
    }

    private fun name(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
}
