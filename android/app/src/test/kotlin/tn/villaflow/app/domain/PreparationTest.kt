package tn.villaflow.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class PreparationTest {
    private val today = LocalDate.of(2026, 12, 18)

    private fun task(
        id: String,
        zone: String = "Cuisine",
        zoneOrder: Int = 1,
        sortOrder: Int = 1,
        required: Boolean = true,
        state: TaskState = TaskState.TODO,
        flag: FlagReason? = null,
        session: String = "s1"
    ) = PrepTask(id, session, zone, zoneOrder, sortOrder, id, null, required, state, null, flag, null, 1)

    private fun session(id: String, state: PrepState, checkin: LocalDate, created: Long = 0) =
        PrepSession(id, id, checkin, null, null, state, null, 1, Instant.ofEpochSecond(created))

    @Test
    fun `points to deal with and points dealt with are counted apart, nothing is lost`() {
        val early = Instant.parse("2026-12-18T09:00:00Z")
        val tasks = listOf(
            task("fridge", flag = FlagReason.REPAIR),
            task(
                "towels"
            ).copy(resolved = FlagReason.MISSING_PRODUCT, resolvedAt = early, resolvedBy = "owner"),
            task("soap", flag = FlagReason.MISSING_PRODUCT).resolvedNow("manager", early.plusSeconds(60)),
            task("lamp")
        )
        val points = tasks.points()
        assertEquals(listOf("fridge"), points.toDeal.map { it.id })
        assertEquals(listOf("soap", "towels"), points.dealt.map { it.id })
        assertEquals(FlagReason.MISSING_PRODUCT, points.dealt.first().resolved)
        assertEquals(1, tasks.closeSummary().flagged)
        assertEquals(task("lamp"), task("lamp").resolvedNow("manager", early))
    }

    @Nested
    inner class Progress {
        @Test
        fun `counts required tasks done over required tasks that apply`() {
            val tasks = listOf(
                task("a", state = TaskState.DONE),
                task("b"),
                task("c", state = TaskState.NOT_APPLICABLE),
                task("d", required = false, state = TaskState.DONE),
                task("e", required = false)
            )
            assertEquals(PrepProgress(1, 2), tasks.progress())
            assertEquals(0.5f, tasks.progress().fraction)
            assertFalse(tasks.progress().isComplete)
        }

        @Test
        fun `no required task that applies gives nothing to measure`() {
            val tasks = listOf(
                task("a", state = TaskState.NOT_APPLICABLE),
                task("b", required = false)
            )
            val progress = tasks.progress()
            assertEquals(PrepProgress(0, 0), progress)
            assertNull(progress.fraction)
            assertNull(emptyList<PrepTask>().progress().fraction)
        }

        @Test
        fun `every required task done or not applicable is complete`() {
            val tasks = listOf(task("a", state = TaskState.DONE), task("b", state = TaskState.NOT_APPLICABLE))
            assertTrue(tasks.progress().isComplete)
            assertEquals(1f, tasks.progress().fraction)
        }

        @Test
        fun `each room has its own progress and counts every task still to do`() {
            val tasks = listOf(
                task("salon", zone = "Salon", zoneOrder = 2, state = TaskState.DONE),
                task("four", zone = "Cuisine", zoneOrder = 1, sortOrder = 2),
                task("frigo", zone = "Cuisine", zoneOrder = 1, sortOrder = 1, state = TaskState.DONE),
                task(
                    "plante",
                    zone = "Cuisine",
                    zoneOrder = 1,
                    sortOrder = 3,
                    required = false,
                    flag = FlagReason.OTHER
                )
            )
            val zones = tasks.zones()
            assertEquals(listOf("Cuisine", "Salon"), zones.map { it.name })
            assertEquals(listOf("frigo", "four", "plante"), zones[0].tasks.map { it.id })
            assertEquals(PrepProgress(1, 2), zones[0].progress)
            assertEquals(2, zones[0].remaining)
            assertEquals(1, zones[0].flagged)
            assertEquals(PrepProgress(1, 1), zones[1].progress)
            assertEquals(0, zones[1].remaining)
        }
    }

    @Nested
    inner class Closing {
        @Test
        fun `flagged and optional tasks never block`() {
            val summary = listOf(
                task("a", state = TaskState.DONE, flag = FlagReason.REPAIR),
                task("b", state = TaskState.NOT_APPLICABLE),
                task("c", required = false)
            ).closeSummary()
            assertEquals(
                CloseSummary(requiredDone = 1, requiredLeft = 0, optionalLeft = 1, flagged = 1),
                summary
            )
            assertTrue(summary.canClose)
        }

        @Test
        fun `a required task to do blocks`() {
            val summary = listOf(task("a"), task("b", state = TaskState.DONE)).closeSummary()
            assertEquals(1, summary.requiredLeft)
            assertFalse(summary.canClose)
        }
    }

    @Nested
    inner class Form {
        @Test
        fun `the check-in is required`() {
            assertEquals(AppError.CHECKIN_DATE_REQUIRED, PrepForm(title = "Arrivée").error(today))
        }

        @Test
        fun `the check-in is never in the past`() {
            assertEquals(AppError.CHECKIN_DATE_PAST, PrepForm(checkinDate = today.minusDays(1)).error(today))
            assertNull(PrepForm(checkinDate = today).error(today))
            assertNull(PrepForm(checkinDate = today.plusDays(4)).error(today))
        }

        @Test
        fun `the check-out is optional and comes after the check-in`() {
            val arrival = today.plusDays(3)
            assertNull(PrepForm(checkinDate = arrival).error(today))
            assertNull(PrepForm(checkinDate = arrival, checkoutDate = arrival.plusDays(4)).error(today))
            assertEquals(
                AppError.CHECKOUT_BEFORE_CHECKIN,
                PrepForm(checkinDate = arrival, checkoutDate = arrival.minusDays(1)).error(today)
            )
        }

        @Test
        fun `leaving the day of the arrival needs a later time`() {
            val day = today.plusDays(2)
            val form = PrepForm(checkinDate = day, checkinTime = LocalTime.of(16, 0), checkoutDate = day)
            assertNull(form.error(today))
            assertEquals(
                AppError.CHECKOUT_BEFORE_CHECKIN,
                form.copy(checkoutTime = LocalTime.of(11, 0)).error(today)
            )
            assertNull(form.copy(checkoutTime = LocalTime.of(18, 0)).error(today))
        }

        @Test
        fun `a check-out time needs its date`() {
            val form = PrepForm(checkinDate = today, checkoutTime = LocalTime.of(11, 0))
            assertEquals(AppError.CHECKOUT_DATE_REQUIRED, form.error(today))
        }
    }

    @Nested
    inner class Sessions {
        @Test
        fun `one open preparation, the past ones latest arrival first`() {
            val data = PrepData(
                sessions = listOf(
                    session("old", PrepState.READY, today.minusDays(30)),
                    session("open", PrepState.IN_PROGRESS, today.plusDays(3)),
                    session("recent", PrepState.READY, today.minusDays(2))
                )
            )
            assertEquals("open", data.open?.id)
            assertEquals(listOf("recent", "old"), data.past.map { it.id })
        }

        @Test
        fun `days until the check-in`() {
            assertEquals(3, session("s", PrepState.IN_PROGRESS, today.plusDays(3)).daysUntilCheckin(today))
            assertEquals(0, session("s", PrepState.IN_PROGRESS, today).daysUntilCheckin(today))
            assertEquals(-2, session("s", PrepState.READY, today.minusDays(2)).daysUntilCheckin(today))
        }

        @Test
        fun `the tasks of a session only, in the order of the villa`() {
            val data = PrepData(
                tasks = listOf(
                    task("b", zoneOrder = 2),
                    task("x", session = "s2"),
                    task("a", zoneOrder = 1)
                )
            )
            assertEquals(listOf("a", "b"), data.tasksOf("s1").map { it.id })
        }
    }
}
