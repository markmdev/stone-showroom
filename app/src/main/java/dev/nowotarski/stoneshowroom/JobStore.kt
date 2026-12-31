package dev.nowotarski.stoneshowroom

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

class JobStore(private val root: File) {
    private val jobs = File(root, "jobs")

    fun image(source: Source) = File(root, "${source.key}/photo")

    private fun record(job: Job) = File(jobs, "${job.id}/choice.json")

    fun save(choice: Choice) {
        check(image(choice.job.source).isFile)
        val file = record(choice.job)
        file.parentFile!!.mkdirs()
        val pending = File(file.parentFile, "choice.tmp")
        pending.outputStream().use {
            it.write(choice.encode())
            it.fd.sync()
        }
        Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE)
    }

    fun list(onUnreadable: () -> Unit): List<Choice> {
        val legacy = File(root, "choice.json")
        if (legacy.isFile) {
            try {
                val file = record(Choice.decode(legacy.readBytes()).job)
                file.parentFile!!.mkdirs()
                check(!file.exists())
                Files.move(legacy.toPath(), file.toPath(), ATOMIC_MOVE)
            } catch (_: Exception) {
                onUnreadable()
            }
        }
        return jobs.listFiles().orEmpty().mapNotNull { dir ->
            val file = File(dir, "choice.json")
            if (!file.isFile) return@mapNotNull null
            try {
                Choice.decode(file.readBytes()).also {
                    require(it.job.id == dir.name && image(it.job.source).isFile)
                }
            } catch (_: Exception) {
                onUnreadable()
                null
            }
        }.sortedByDescending { it.date.toInstant() }
    }
}
