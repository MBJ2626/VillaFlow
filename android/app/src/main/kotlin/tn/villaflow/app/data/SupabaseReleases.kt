package tn.villaflow.app.data

import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.DownloadStatus
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.downloadAuthenticatedToAsFlow
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Release
import tn.villaflow.app.domain.Releases

private const val BUCKET = "releases"

@Serializable
private data class ReleaseRow(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    val notes: String,
    val mandatory: Boolean,
    @SerialName("file_size") val fileSize: Long,
    val sha256: String,
    @SerialName("storage_path") val storagePath: String
)

/** Keeps one file at most, in the cache. */
class SupabaseReleases(private val postgrest: Postgrest, private val storage: Storage, cache: File) :
    Releases {
    private val folder = File(cache, "updates")

    override suspend fun newerThan(versionCode: Int): List<Release> = serverCall {
        postgrest.from("app_releases").select { filter { gt("version_code", versionCode) } }
            .decodeList<ReleaseRow>()
            .map {
                Release(
                    it.versionCode,
                    it.versionName,
                    it.notes,
                    it.mandatory,
                    it.fileSize,
                    it.sha256,
                    it.storagePath
                )
            }
    }

    override suspend fun fetch(release: Release, onProgress: (Float) -> Unit): File = serverCall {
        withContext(Dispatchers.IO) {
            val file = File(folder, release.path)
            if (!file.matches(release)) {
                folder.deleteRecursively()
                folder.mkdirs()
                storage.from(BUCKET).downloadAuthenticatedToAsFlow(release.path, file).collect { status ->
                    if (status is DownloadStatus.Progress) {
                        onProgress((status.totalBytesReceived.toFloat() / release.size).coerceIn(0f, 1f))
                    }
                }
                if (!file.matches(release)) {
                    file.delete()
                    throw AppException(AppError.UPDATE_DAMAGED)
                }
            }
            file
        }
    }

    private fun File.matches(release: Release): Boolean {
        if (length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(inputStream(), digest).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (input.read(buffer) >= 0) continue
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == release.sha256
    }
}
