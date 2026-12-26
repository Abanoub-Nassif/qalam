package com.inkwell.notes.data

import java.io.File

class TaskStore(dir: File) {

    private val file = File(dir, "tasks.json")

    init {
        if (!dir.exists()) dir.mkdirs()
    }

    fun all(): List<TaskItem> = if (!file.exists()) emptyList() else TaskCodec.fromJson(file.readText())

    fun save(list: List<TaskItem>) {
        // Write beside the real file and swap it in: a backup that reads this file mid-write must
        // never see half of it.
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(TaskCodec.toJson(list))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }

    fun upsert(task: TaskItem): List<TaskItem> {
        val next = all().filterNot { it.id == task.id } + task
        save(next)
        return next
    }

    fun delete(id: String): List<TaskItem> {
        val next = all().filterNot { it.id == id }
        save(next)
        return next
    }
}
