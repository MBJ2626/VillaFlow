package tn.villaflow.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.villaflow.app.data.local.CachedRow
import tn.villaflow.app.data.local.LocalDatabase
import tn.villaflow.app.data.local.QueuedRow
import tn.villaflow.app.data.local.SavedVilla
import tn.villaflow.app.data.local.readEverythingAgain

private const val NAME = "upgrade-test.db"

@RunWith(AndroidJUnit4::class)
class LocalDatabaseUpgradeTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun open() = Room
        .databaseBuilder(context, LocalDatabase::class.java, NAME)
        .addMigrations(readEverythingAgain)
        .build()

    @After
    fun delete() {
        context.deleteDatabase(NAME)
    }

    @Test
    fun theCopyOfTheServerIsForgottenButNotWhatWaits() = runBlocking<Unit> {
        open().apply {
            dao().save(SavedVilla("v", "me", "{}", readAt = 1))
            dao().save(listOf(CachedRow("CHANGE", "c", "{}"), CachedRow("EXPENSE", "e", "{}")))
            dao().enqueue(QueuedRow("op", "me", "v", "{}", 1, "PENDING", null, 0))
            close()
        }
        // Both versions have the same tables.
        SQLiteDatabase
            .openDatabase(context.getDatabasePath(NAME).path, null, SQLiteDatabase.OPEN_READWRITE)
            .use { it.version = 1 }

        open().apply {
            assertTrue(dao().rows().isEmpty())
            assertEquals("v", dao().savedVilla()?.villaId)
            assertNull("the villa is read again before it is shown", dao().savedVilla()?.readAt)
            assertEquals(listOf("op"), dao().queue().map { it.operationId })
            close()
        }
    }
}
