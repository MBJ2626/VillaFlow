package tn.villaflow.app.domain

import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tn.villaflow.app.FakeConnectivity

private const val INSTALLED = 6

private fun release(code: Int, mandatory: Boolean = false) =
    Release(code, "0.$code.0", "Nouveautés", mandatory, 3_500_000, "a".repeat(64), "villaflow-$code.apk")

private class FakeReleases : Releases {
    var published = listOf(release(7))
    var readings = 0
    var error: AppError? = null

    /** The server answers at once, unless the test sets this. */
    var answer: CompletableDeferred<Unit>? = null

    /** The download lasts until the test completes it. */
    var file = CompletableDeferred<File>()
    var fetched = 0

    override suspend fun newerThan(versionCode: Int): List<Release> {
        readings++
        answer?.await()
        error?.let { throw AppException(it) }
        return published.filter { it.versionCode > versionCode }
    }

    override suspend fun fetch(release: Release, onProgress: (Float) -> Unit): File {
        fetched++
        error?.let { throw AppException(it) }
        onProgress(0.5f)
        return file.await()
    }
}

private class FakeInstaller : AppInstaller {
    override var isAllowed = true
    val installed = mutableListOf<File>()
    var error: AppError? = null

    /** The person has not answered Android yet. */
    var answer = CompletableDeferred<Unit>()

    override suspend fun install(file: File) {
        installed += file
        error?.let { throw AppException(it) }
        answer.await()
    }
}

private class MovingClock(var now: Instant = Instant.parse("2026-12-17T09:00:00Z")) : Clock() {
    override fun instant() = now

    override fun getZone() = ZoneOffset.UTC

    override fun withZone(zone: java.time.ZoneId) = this
}

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatesTest {
    private val releases = FakeReleases()
    private val installer = FakeInstaller()
    private val connectivity = FakeConnectivity()
    private val clock = MovingClock()
    private val apk = File("villaflow-7.apk")

    private fun TestScope.launchApp() = Updates(
        InstalledVersion(INSTALLED),
        releases,
        installer,
        connectivity,
        clock,
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
    )

    @Test
    fun `nothing to install when the phone has the last version`() {
        assertNull(updateFrom(INSTALLED, emptyList()))
        assertNull(updateFrom(INSTALLED, listOf(release(5), release(6, mandatory = true))))
    }

    @Test
    fun `the last version is offered, whatever the order`() {
        val update = updateFrom(INSTALLED, listOf(release(7), release(9), release(8)))
        assertEquals(9, update?.release?.versionCode)
    }

    @Test
    fun `a mandatory version that was skipped still counts`() {
        assertEquals(true, updateFrom(INSTALLED, listOf(release(7, mandatory = true), release(8)))?.mandatory)
        assertEquals(false, updateFrom(7, listOf(release(7, mandatory = true), release(8)))?.mandatory)
    }

    @Test
    fun `offered at launch, then put off until the next launch or the next day`() = runTest {
        val updates = launchApp()
        updates.check()
        assertEquals(7, updates.shown.value?.update?.release?.versionCode)

        updates.later()
        assertNull(updates.shown.value)
        assertEquals(7, updates.state.value?.update?.release?.versionCode, "still in the settings")

        // Back from the camera: no new reading, no new question.
        updates.check()
        assertNull(updates.shown.value)
        assertEquals(1, releases.readings)

        clock.now += Duration.ofHours(7)
        updates.check()
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
    }

    @Test
    fun `the settings look again at once, without asking again`() = runTest {
        val updates = launchApp()
        updates.check()
        updates.later()
        updates.check(now = true)
        assertEquals(2, releases.readings)
        assertNull(updates.shown.value)
        updates.open()
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
    }

    @Test
    fun `a failed check says nothing and is tried again`() = runTest {
        releases.error = AppError.NETWORK
        val updates = launchApp()
        updates.check()
        assertNull(updates.state.value)
        releases.error = null
        updates.check()
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
    }

    @Test
    fun `a mandatory version cannot be put off, but never blocks a phone without network`() = runTest {
        releases.published = listOf(release(7, mandatory = true))
        val updates = launchApp()
        updates.check()
        updates.later()
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
        connectivity.online.value = false
        assertNull(updates.shown.value)
        connectivity.online.value = true
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
    }

    @Test
    fun `downloads, then hands the file to Android`() = runTest {
        val updates = launchApp()
        updates.check()
        updates.start()
        assertEquals(UpdateStep.DOWNLOADING, updates.shown.value?.step)
        assertEquals(0.5f, updates.shown.value?.progress)
        releases.file.complete(apk)
        assertEquals(UpdateStep.INSTALLING, updates.shown.value?.step)
        assertEquals(listOf(apk), installer.installed)
        // Still the old app: the person said no to Android.
        installer.answer.complete(Unit)
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)
        assertNull(updates.shown.value?.error)
    }

    @Test
    fun `a download can be abandoned`() = runTest {
        val updates = launchApp()
        updates.check()
        updates.start()
        updates.later()
        releases.file.complete(apk)
        assertNull(updates.shown.value)
        assertTrue(installer.installed.isEmpty())
    }

    @Test
    fun `a failure is explained and can be retried`() = runTest {
        val updates = launchApp()
        updates.check()
        releases.error = AppError.UPDATE_DAMAGED
        updates.start()
        assertEquals(AppError.UPDATE_DAMAGED, updates.shown.value?.error)
        assertEquals(UpdateStep.OFFERED, updates.shown.value?.step)

        releases.error = null
        releases.file.complete(apk)
        installer.error = AppError.UPDATE_REFUSED
        updates.start()
        assertEquals(AppError.UPDATE_REFUSED, updates.shown.value?.error)
    }

    @Test
    fun `asks for the permission of Android first, then goes on by itself`() = runTest {
        installer.isAllowed = false
        val updates = launchApp()
        updates.check()
        updates.start()
        assertEquals(UpdateStep.NOT_ALLOWED, updates.shown.value?.step)
        assertEquals(0, releases.fetched)

        updates.check()
        assertEquals(UpdateStep.NOT_ALLOWED, updates.shown.value?.step, "back without having allowed it")
        installer.isAllowed = true
        updates.check()
        assertEquals(UpdateStep.DOWNLOADING, updates.shown.value?.step)
    }

    @Test
    fun `a check never interrupts a download`() = runTest {
        val updates = launchApp()
        updates.check()
        updates.start()
        clock.now += Duration.ofHours(7)
        updates.check()
        assertEquals(UpdateStep.DOWNLOADING, updates.shown.value?.step)
        assertFalse(releases.file.isCancelled)
        assertEquals(1, releases.readings)
    }

    @Test
    fun `a late answer does not bring back the question during a download`() = runTest {
        val updates = launchApp()
        updates.check()
        val late = CompletableDeferred<Unit>()
        releases.answer = late
        updates.check(now = true)
        updates.start()
        late.complete(Unit)
        assertEquals(UpdateStep.DOWNLOADING, updates.shown.value?.step)
    }
}
