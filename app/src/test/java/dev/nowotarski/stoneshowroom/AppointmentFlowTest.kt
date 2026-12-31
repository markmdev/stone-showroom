package dev.nowotarski.stoneshowroom

import android.graphics.Bitmap
import android.net.Uri
import dev.nowotarski.stoneshowroom.content.DeskSwitch
import dev.nowotarski.stoneshowroom.layout.Mm
import dev.nowotarski.stoneshowroom.layout.Origin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*
import java.io.File
import java.util.UUID

class AppointmentFlowTest {
    @get:Rule val folder = TemporaryFolder()
    private val io = StandardTestDispatcher()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val files = mock(SlabFiles::class.java)
    private val bitmap = mock(Bitmap::class.java)
    private val uri = mock(Uri::class.java)
    private val sample = Photo(Source("sample", "slab.png"), bitmap, 1280, 636)
    private val session = Appointment(files, io, scope)
    private val switch = DeskSwitch(session)

    @Before fun prepare() {
        val store = JobStore(folder.root)
        store.image(sample.source).apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        `when`(files.jobs).thenReturn(store)
        `when`(files.sample()).thenReturn(sample)
    }

    @After fun close() = scope.cancel()

    private fun finishFiles() {
        io.scheduler.advanceUntilIdle()
        assertFalse(session.busy)
    }

    private fun savedSample(): Choice {
        session.open()
        finishFiles()
        assertFalse(session.hasDeskEdits)
        session.save()
        finishFiles()
        return session.saved!!
    }

    @Test fun deliveredPhotoWaitsForOpeningAndReplacesTheRestoredPhotoExactlyOnce() {
        val picked = Photo(Source(UUID.randomUUID().toString(), "picked.png"), bitmap, 1280, 636)
        `when`(files.importPhoto(uri)).thenReturn(picked)
        session.open()
        assertTrue(session.busy)
        assertNull(session.photo)
        session.importPhoto(uri)
        verify(files, never()).importPhoto(uri)
        finishFiles()
        verify(files).importPhoto(uri)
        assertSame(picked, session.photo)
        assertEquals(picked.source, session.draft!!.source)
        assertNull(session.saved)
    }

    @Test fun interruptedExportNoticeSurvivesTheInFlightOpen() {
        session.open()
        session.finishExport(uri)
        assertTrue(session.busy)
        assertTrue(session.message.isEmpty())
        finishFiles()
        assertSame(sample, session.photo)
        assertNull(session.export)
        val notice = session.message
        assertTrue(notice.isNotBlank())
        session.finishExport(uri)
        assertEquals(session.message, notice)
    }

    @Test fun savingARenamedMatchPreservesTheExistingJobAndBothPlacements() {
        session.open()
        finishFiles()
        session.edit(session.draft!!.edit(name = "Alba24"))
        val matched = session.trial!!.layout.copy(
            topAt = Origin(Mm("47"), Mm("30")), endAt = Origin(Mm("94.4"), Mm("903.851"))
        )
        session.show(matched)
        session.save()
        finishFiles()
        val original = session.saved!!
        session.edit(session.draft!!.edit(name = "Alba42"))
        session.save()
        finishFiles()
        val corrected = session.saved!!
        assertNotEquals(original.job.id, corrected.job.id)
        assertEquals(matched, corrected.job.layout)
        assertEquals(setOf(original, corrected), files.jobs.list { fail() }.toSet())
    }

    @Test fun switchingJobsWaitsForSaveAndLoadsTheRequestedJobAfterPublication() {
        val first = savedSample()
        `when`(files.open(first.job)).thenReturn(sample)
        session.edit(session.draft!!.edit(name = "Second slab"))
        session.save()
        finishFiles()
        val second = session.saved!!
        session.show(second.job.layout.copy(endAt = Origin(Mm("354.8"), Mm("940"))))
        val moved = session.trial!!
        switch.request { session.reopen(first.job.id) }
        assertTrue(switch.confirming)
        assertEquals(moved, session.trial)
        switch.save()
        assertTrue(session.busy)
        assertEquals(second, session.saved)
        finishFiles()
        assertFalse(switch.confirming)
        assertEquals(first, session.saved)
        assertEquals(moved, files.jobs.list { fail() }.single { it.job.id == second.job.id }.job)
    }

    @Test fun choosingAPhotoCanBeKeptDiscardedOrCancelledWithoutErasingTheTrial() {
        val choice = savedSample()
        var pickerLaunches = 0
        val pick = { pickerLaunches += 1 }
        switch.request(pick)
        assertEquals(1, pickerLaunches)
        session.edit(session.draft!!.edit(name = "Correction"))
        val trial = session.trial
        switch.request(pick)
        assertTrue(switch.confirming)
        assertEquals(1, pickerLaunches)
        switch.keepEditing()
        assertFalse(switch.confirming)
        assertEquals(trial, session.trial)
        switch.request(pick)
        switch.proceed()
        assertEquals(2, pickerLaunches)
        assertEquals(trial, session.trial)
        assertEquals(choice, files.jobs.list { fail() }.single())
    }

    @Test fun partialEditsAndFailedWritesCannotSilentlySwitchAway() {
        val first = savedSample()
        session.edit(session.draft!!.edit(name = ""))
        var switched = false
        switch.request { switched = true }
        switch.save()
        assertTrue(switch.confirming)
        assertFalse(switched)
        switch.keepEditing()
        session.edit(session.draft!!.edit(name = "New name"))
        val trial = session.trial!!
        assertTrue(File(folder.root, "jobs/${trial.id}/choice.tmp").mkdirs())
        switch.request { switched = true }
        switch.save()
        finishFiles()
        assertFalse(switched)
        assertTrue(switch.confirming)
        assertEquals(trial, session.trial)
        assertEquals(first, files.jobs.list { fail() }.single())
    }
}
