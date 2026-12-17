package tn.villaflow.app.domain

import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The version of the app that is running. */
data class InstalledVersion(val code: Int)

/** A version published for the phones. */
data class Release(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val mandatory: Boolean,
    val size: Long,
    val sha256: String,
    val path: String
)

data class AppUpdate(val release: Release, val mandatory: Boolean)

/** The last version, mandatory as soon as one of those it replaces is. */
fun updateFrom(installed: Int, releases: List<Release>): AppUpdate? {
    val newer = releases.filter { it.versionCode > installed }
    return newer.maxByOrNull { it.versionCode }?.let { last -> AppUpdate(last, newer.any { it.mandatory }) }
}

interface Releases {
    suspend fun newerThan(versionCode: Int): List<Release>

    /** The file of this version, once checked. Throws [AppException]. */
    suspend fun fetch(release: Release, onProgress: (Float) -> Unit): File
}

interface AppInstaller {
    /** Android lets this app install its own updates. */
    val isAllowed: Boolean

    /** Returns if the person says no. After a yes, Android closes the app. Throws [AppException]. */
    suspend fun install(file: File)
}

enum class UpdateStep { OFFERED, NOT_ALLOWED, DOWNLOADING, INSTALLING }

data class UpdateState(
    val update: AppUpdate,
    val step: UpdateStep = UpdateStep.OFFERED,
    val progress: Float = 0f,
    val error: AppError? = null,
    /** False once the person has put it off. */
    val asking: Boolean = true
)

/** The app comes back to front many times a day, for example from the camera. */
private val CHECK_EVERY = Duration.ofHours(6)

@Singleton
class Updates @Inject constructor(
    private val installed: InstalledVersion,
    private val releases: Releases,
    private val installer: AppInstaller,
    connectivity: Connectivity,
    private val clock: Clock,
    private val scope: CoroutineScope
) {
    private val current = MutableStateFlow<UpdateState?>(null)
    private var checkedAt: Instant? = null
    private var checking: Job? = null
    private var installing: Job? = null

    /** Null when the app is up to date, as far as it knows. */
    val state: StateFlow<UpdateState?> = current.asStateFlow()

    /** What has to be on screen now. Without network, even a mandatory version lets people work. */
    val shown: StateFlow<UpdateState?> =
        combine(current, connectivity.online) { state, online ->
            state?.takeIf { it.asking && (online || !it.update.mandatory) }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** When the app comes to front. [now] does not wait for the next reading, nor asks again. */
    fun check(now: Boolean = false) {
        if (current.value?.step == UpdateStep.NOT_ALLOWED) {
            if (installer.isAllowed) start()
            return
        }
        if (installing?.isActive == true || checking?.isActive == true) return
        if (!now && checkedAt?.plus(CHECK_EVERY)?.isAfter(clock.instant()) == true) return
        checking =
            scope.launch {
                try {
                    val found = updateFrom(installed.code, releases.newerThan(installed.code))
                    checkedAt = clock.instant()
                    current.update { before ->
                        val putOff = now && before?.update == found && before?.asking == false
                        found?.let { UpdateState(it, asking = !putOff) }
                    }
                } catch (_: AppException) {
                    // Nobody asked for it: the next return to the app tries again.
                    return@launch
                }
            }
    }

    /** From the settings, after having put it off. */
    fun open() = change { it.copy(asking = true) }

    fun later() {
        if (current.value?.update?.mandatory != false) return
        installing?.cancel()
        change { UpdateState(it.update, asking = false) }
    }

    fun start() {
        val update = current.value?.update ?: return
        // Its answer would put the question back over the download.
        checking?.cancel()
        installing?.cancel()
        if (!installer.isAllowed) {
            change { UpdateState(update, UpdateStep.NOT_ALLOWED) }
            return
        }
        change { UpdateState(update, UpdateStep.DOWNLOADING) }
        installing =
            scope.launch {
                val error =
                    try {
                        val file = releases.fetch(update.release) { part ->
                            change { it.copy(progress = part) }
                        }
                        change { it.copy(step = UpdateStep.INSTALLING) }
                        installer.install(file)
                        null
                    } catch (e: AppException) {
                        e.error
                    }
                change { UpdateState(update, error = error) }
            }
    }

    private fun change(next: (UpdateState) -> UpdateState) = current.update { it?.let(next) }
}
