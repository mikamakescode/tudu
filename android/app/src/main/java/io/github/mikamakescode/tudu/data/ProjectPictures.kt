package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The pictures on project pages, kept in the phone's cache after the first look so they show offline too. */
object ProjectPictures {
    private fun dir(context: Context) = File(context.cacheDir, "project-images")

    suspend fun bytes(context: Context, api: Api, id: Long): ByteArray? = withContext(Dispatchers.IO) {
        val f = File(dir(context), "$id")
        if (f.exists()) return@withContext f.readBytes()
        runCatching { api.projectImage(id) }.getOrNull()?.also { save(context, id, it) }
    }

    /** Written under another name first, so a half-written picture is never shown. */
    fun save(context: Context, id: Long, bytes: ByteArray) {
        runCatching {
            val d = dir(context).apply { mkdirs() }
            val tmp = File(d, "$id.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(File(d, "$id"))
        }
    }

    fun forget(context: Context, id: Long) {
        File(dir(context), "$id").delete()
    }

    fun clear(context: Context) {
        dir(context).deleteRecursively()
    }
}
