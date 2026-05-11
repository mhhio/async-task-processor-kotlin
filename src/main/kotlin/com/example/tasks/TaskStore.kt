package com.example.tasks

import com.example.tasks.model.Task
import com.example.tasks.model.TaskStatus
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory task state. Deliberately the simplest possible thing that works for the take-home.
 *
 * Trade-off: a pod restart loses every task record, and multiple replicas can't share state.
 * In production this would be DynamoDB (single table, partition by id, TTL on COMPLETED rows)
 * or Postgres — see README §7. Kept in-memory here to avoid a database dependency on Codility.
 *
 * `ConcurrentHashMap` (not a synchronized map) because reads outnumber writes by a large margin
 * and `computeIfPresent` gives us a lock-free atomic read-modify-write for status updates.
 */
@Component
class TaskStore {
    private val tasks = ConcurrentHashMap<UUID, Task>()

    fun save(task: Task): Task {
        tasks[task.id] = task
        return task
    }

    fun get(id: UUID): Task? = tasks[id]

    fun all(): List<Task> = tasks.values.sortedByDescending { it.createdAt }

    fun update(id: UUID, status: TaskStatus, result: Any? = null, error: String? = null): Task? {
        return tasks.computeIfPresent(id) { _, t ->
            t.copy(status = status, result = result, error = error, updatedAt = Instant.now())
        }
    }
}
