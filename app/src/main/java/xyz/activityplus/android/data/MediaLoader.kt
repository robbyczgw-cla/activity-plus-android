package xyz.activityplus.android.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import xyz.activityplus.android.core.MediaCheck
import xyz.activityplus.android.core.MediaCheck.Hashed
import xyz.activityplus.android.core.MediaCheck.Item
import xyz.activityplus.android.core.MediaCheck.Kind

/**
 * Reads the media list from MediaStore and, on request, hashes duplicate candidates in full. Everything stays on the phone.
 */
object MediaLoader {
    private fun columns(kind: Kind): Array<String> = buildList {
        add(MediaStore.MediaColumns._ID)
        add(MediaStore.MediaColumns.DISPLAY_NAME)
        add(MediaStore.MediaColumns.SIZE)
        add(MediaStore.MediaColumns.MIME_TYPE)
        add(MediaStore.MediaColumns.DATE_ADDED)
        add(MediaStore.MediaColumns.DATE_MODIFIED)
        add(MediaStore.MediaColumns.RELATIVE_PATH)
        // Android 10 and some OEM providers omit DURATION on images or DATE_TAKEN on audio.
        if (kind != Kind.AUDIO) add(MediaStore.MediaColumns.DATE_TAKEN)
        if (kind != Kind.IMAGE) add(MediaStore.MediaColumns.DURATION)
    }.toTypedArray()

    private fun collection(kind: Kind): Uri = when (kind) {
        Kind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        Kind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        Kind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    fun uri(item: Item): Uri = ContentUris.withAppendedId(collection(item.kind), item.id)

    /** Only the kinds [access] allows; a kind that fails to read is left out, not fatal. */
    fun load(context: Context, access: MediaCheck.Access): List<Item> {
        val out = ArrayList<Item>()
        if (access.images) out += read(context, Kind.IMAGE)
        if (access.videos) out += read(context, Kind.VIDEO)
        if (access.audio) out += read(context, Kind.AUDIO)
        return out
    }

    private fun read(context: Context, kind: Kind): List<Item> {
        val out = ArrayList<Item>()
        try {
            context.contentResolver.query(collection(kind), columns(kind), null, null, null)?.use { c ->
                val id = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val name = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val size = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val mime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val taken = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val added = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modified = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val path = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val duration = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
                while (c.moveToNext()) {
                    val bytes = c.getLong(size)
                    if (bytes <= 0) continue
                    out += Item(
                        id = c.getLong(id),
                        kind = kind,
                        name = if (name >= 0) c.getString(name) ?: "" else "",
                        size = bytes,
                        mime = if (mime >= 0) c.getString(mime) ?: "" else "",
                        takenMillis = if (taken >= 0) c.getLong(taken) else 0L,
                        // DATE_ADDED and DATE_MODIFIED are in seconds, DATE_TAKEN in milliseconds.
                        addedMillis = if (added >= 0) c.getLong(added) * 1000 else 0L,
                        modifiedMillis = if (modified >= 0) c.getLong(modified) * 1000 else 0L,
                        path = if (path >= 0) c.getString(path) ?: "" else "",
                        durationMillis = if (duration >= 0) c.getLong(duration) else 0L,
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission revoked while the screen was open: nothing of this kind.
        } catch (e: Exception) {
            // A media provider that refuses a column or fails: this kind is left out, the others still show.
            Log.w("MediaLoader", "Could not read $kind", e)
        }
        return out
    }

    /**
     * Hashes the candidates one by one on the calling (background) thread. Cancelling the coroutine
     * also stops while reading a file. Files that cannot be read are skipped.
     */
    suspend fun hash(context: Context, candidates: List<Item>, onProgress: (done: Int) -> Unit): List<Hashed> {
        val out = ArrayList<Hashed>()
        candidates.forEachIndexed { i, item ->
            currentCoroutineContext().ensureActive()
            val jobContext = currentCoroutineContext()
            val hash = try {
                context.contentResolver.openInputStream(uri(item))?.use { MediaCheck.fullHash(it, item.size) { jobContext.ensureActive() } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (hash != null) out += Hashed(item, hash)
            onProgress(i + 1)
        }
        return out
    }
}
