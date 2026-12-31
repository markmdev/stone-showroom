package dev.nowotarski.stoneshowroom

import dev.nowotarski.stoneshowroom.layout.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime
import java.util.UUID

class JobStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val store get() = JobStore(folder.root)
    private val time = ZonedDateTime.parse("2026-11-24T11:15:01Z")

    private fun fixture(index: Int): Choice {
        val source = Source(UUID.randomUUID().toString(), "marble.png")
        val photo = store.image(source)
        photo.parentFile!!.mkdirs()
        photo.writeBytes(byteArrayOf(index.toByte(), 2, 4))
        val stock = Sizes(Mm("120"), Mm("60"), Mm("82"), Mm("20"), Mm("42"), Mm("2"))
        val job = Draft(source, 120, 60).edit("Shop $index", Measurements.from(stock, MeasureUnit.MM)).job!!
        return Choice(job, time.plusMinutes(index.toLong()))
    }

    private fun read() = store.list { fail("Unexpected unreadable job") }

    @Test fun sameNamedSourcesReopenByJobInSelectionOrderWithoutTheExternalFile() {
        val jobs = (1..25).map { fixture(it) }
        jobs.reversed().forEach { store.save(it) }
        assertEquals(jobs.reversed(), read())
        jobs.forEachIndexed { index, choice ->
            assertEquals(index + 1, store.image(choice.job.source).readBytes().first().toInt())
        }
        val revision = jobs.first().copy(date = time.plusDays(2))
        store.save(revision)
        assertEquals(listOf(revision) + jobs.drop(1).reversed(), read())
    }

    @Test fun oldSingleRecordMovesOnceAndTheOriginalImageSurvives() {
        val job = fixture(1)
        val old = File(folder.root, "choice.json")
        val bytes = job.encode().decodeToString().replace(job.job.id, "0123ABCD")
            .replace("\"ex\":\"0\"", "\"ex\":\"0.000\"").toByteArray()
        old.writeBytes(bytes)
        val expected = job.copy(job = job.job.copy(id = "0123ABCD"))
        repeat(2) { assertEquals(listOf(expected), read()) }
        assertFalse(old.exists())
        assertArrayEquals(bytes, File(folder.root, "jobs/0123ABCD/choice.json").readBytes())
        assertTrue(store.image(job.job.source).isFile)
    }

    @Test fun failedAndInterruptedWritesLeaveTheLastCompleteRecord() {
        val prior = fixture(2)
        store.save(prior)
        val temp = File(folder.root, "jobs/${prior.job.id}/choice.tmp")
        temp.writeText("{")
        assertEquals(listOf(prior), read())
        assertTrue(temp.delete())
        assertTrue(temp.mkdir())
        assertThrows(IOException::class.java) { store.save(prior.copy(date = time)) }
        assertEquals(listOf(prior), read())
        val unsaved = fixture(3)
        store.image(unsaved.job.source).delete()
        assertThrows(IllegalStateException::class.java) { store.save(unsaved) }
        assertEquals(listOf(prior), read())
    }

    @Test fun corruptOrOverlappingChoicesAreNeverRepairedOrPublished() {
        val good = fixture(1)
        val bad = fixture(2)
        listOf(good, bad).forEach { store.save(it) }
        val file = File(folder.root, "jobs/${bad.job.id}/choice.json")
        val invalid = file.readText().replace("\"ey\":\"22\"", "\"ey\":\"0\"")
        file.writeText(invalid)
        var failures = 0
        assertEquals(listOf(good), store.list { failures++ })
        assertEquals(1, failures)
        assertEquals(invalid, file.readText())
        assertThrows(IllegalArgumentException::class.java) { Source("../../other", "photo.png") }
    }
}
