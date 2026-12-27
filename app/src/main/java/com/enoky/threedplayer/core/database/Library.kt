package com.enoky.threedplayer

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.documentfile.provider.DocumentFile
import androidx.room.*
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Entity
data class Video(
    @PrimaryKey val uri: String,
    val name: String,
    val folder: String = "",
    val position: Long = 0,
    val duration: Long = 0,
    val watched: Long = 0,
    val favorite: Boolean = false,
    @Embedded(prefix = "stereo_") val stereo: StereoSettings? = null,
)

@Dao
interface Videos {
    @Query("SELECT * FROM Video ORDER BY watched DESC, name COLLATE NOCASE")
    fun all(): Flow<List<Video>>

    @Query("SELECT * FROM Video WHERE uri=:uri") suspend fun get(uri: String): Video?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(videos: List<Video>)

    @Query("UPDATE Video SET position=:position, duration=:duration, watched=:time WHERE uri=:uri")
    suspend fun progress(uri: String, position: Long, duration: Long, time: Long)

    @Query("UPDATE Video SET favorite=NOT favorite WHERE uri=:uri") suspend fun toggle(uri: String)

    @Query("UPDATE Video SET position=0, watched=0") suspend fun clearHistory()

    @Update suspend fun update(video: Video)

    @Transaction
    suspend fun remember(uri: String, settings: StereoSettings?) {
        get(uri)?.let { update(it.copy(stereo = settings)) }
    }
}

@Database(entities = [Video::class], version = 1, exportSchema = false)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun videos(): Videos
}

private val Context.preferences by preferencesDataStore("preferences")

@Singleton
class Library @Inject constructor(@ApplicationContext private val context: Context) {
    val dao =
        Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db").build().videos()
    private val resolver = context.contentResolver
    private val glassesKey = stringPreferencesKey("glasses")
    val glasses = context.preferences.data.map { GlassesType.valueOf(it[glassesKey] ?: "RED") }

    suspend fun setGlasses(type: GlassesType) {
        context.preferences.edit { it[glassesKey] = type.name }
    }

    fun grant(uri: Uri) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            /* An Open With grant can be temporary. */
        }
    }

    suspend fun resolve(uri: Uri): Video =
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content" || uri.scheme == "file") { "Select a local video" }
            val id = uri.toString()
            dao.get(id)
                ?: run {
                    val name =
                        if (uri.scheme == "file") uri.lastPathSegment ?: "Video"
                        else
                            resolver
                                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                                ?: uri.lastPathSegment
                                ?: "Video"
                    Video(id, name).also { dao.insert(listOf(it)) }
                }
        }

    suspend fun scan(tree: Uri?): Int =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<Video>()
            if (tree == null) {
                val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                val columns = arrayOf("_id", "_display_name", "bucket_display_name")
                resolver.query(base, columns, null, null, null)?.use {
                    while (it.moveToNext()) {
                        ensureActive()
                        results +=
                            Video(
                                ContentUris.withAppendedId(base, it.getLong(0)).toString(),
                                it.getString(1) ?: "Video",
                                it.getString(2) ?: "Device",
                            )
                    }
                }
            } else {
                val root = requireNotNull(DocumentFile.fromTreeUri(context, tree))
                val pending = ArrayDeque(listOf(root))
                val visited = hashSetOf<Uri>()
                while (pending.isNotEmpty()) {
                    ensureActive()
                    val folder = pending.removeFirst()
                    if (!visited.add(folder.uri)) continue
                    val label = folder.name ?: "Folder"
                    for (file in folder.listFiles()) {
                        ensureActive()
                        val name = file.name ?: continue
                        val mime = file.type
                        if (file.isDirectory) pending.add(file)
                        else if (
                            mime?.startsWith("video/") == true ||
                                name.substringAfterLast('.').lowercase() in extensions
                        )
                            results += Video(file.uri.toString(), name, label)
                    }
                }
            }
            dao.insert(results)
            results.size
        }

    private val extensions = setOf("mp4", "mkv", "m4v", "webm", "mov", "ts", "m2ts")
}
