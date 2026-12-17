package tn.villaflow.app.data

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.github.jan.supabase.storage.storage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Release

class SupabaseReleasesTest {
    @TempDir lateinit var cache: File

    private val requests = mutableListOf<HttpRequestData>()
    private val apk = ByteArray(200_000) { (it % 251).toByte() }
    private val sha256 =
        MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val size = apk.size.toLong()
    private val release = Release(7, "0.7.0", "Nouveautés", false, size, sha256, "villaflow-7.apk")

    private fun releases(answer: ByteArray): SupabaseReleases {
        val client =
            createSupabaseClient("http://localhost", "anon") {
                httpEngine =
                    MockEngine { request ->
                        requests += request
                        val headers =
                            headersOf(
                                HttpHeaders.ContentType to listOf("application/json"),
                                HttpHeaders.ContentLength to listOf("${answer.size}")
                            )
                        respond(answer, headers = headers)
                    }
                install(Postgrest)
                // The default one needs an Android device.
                install(Storage) { resumable { cache = MemoryResumableCache() } }
            }
        return SupabaseReleases(client.postgrest, client.storage, cache)
    }

    @Test
    fun `reads the versions after the installed one`() = runTest {
        val answer =
            """[{"version_code":7,"version_name":"0.7.0","notes":"Nouveautés","mandatory":true,
                "file_size":12,"sha256":"abc","storage_path":"villaflow-7.apk",
                "published_at":"2026-12-17T09:00:00+00:00"}]"""
        val read = releases(answer.toByteArray()).newerThan(6)
        assertEquals(listOf(Release(7, "0.7.0", "Nouveautés", true, 12, "abc", "villaflow-7.apk")), read)
        assertEquals("gt.6", requests.single().url.parameters["version_code"])
    }

    @Test
    fun `keeps a file that is exactly what was published`() = runTest {
        File(cache, "updates").mkdirs()
        val old = File(cache, "updates/villaflow-5.apk").apply { writeText("old") }
        val progress = mutableListOf<Float>()
        val file = releases(apk).fetch(release) { progress += it }
        assertArrayEquals(apk, file.readBytes())
        assertEquals(1f, progress.last())
        assertFalse(old.exists())
    }

    @Test
    fun `does not download twice what is already there`() = runTest {
        releases(apk).fetch(release) {}
        requests.clear()
        releases(apk).fetch(release) {}
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `refuses and deletes a file that was cut or replaced`() = runTest {
        for (wrong in listOf(apk.copyOf(1000), apk.clone().also { it[5] = 99 })) {
            val error = assertThrows<AppException> { releases(wrong).fetch(release) {} }
            assertEquals(AppError.UPDATE_DAMAGED, error.error)
            assertEquals(0, File(cache, "updates").listFiles()!!.size)
        }
    }
}
