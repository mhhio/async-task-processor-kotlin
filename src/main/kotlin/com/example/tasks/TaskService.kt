package com.example.tasks

import com.example.tasks.handlers.HandlerRegistry
import com.example.tasks.model.Task
import com.example.tasks.model.TaskMessage
import com.example.tasks.model.TaskRequest
import com.example.tasks.model.TaskStatus
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.UUID

@Service
class TaskService(
    private val store: TaskStore,
    private val queue: TaskQueue,
    private val registry: HandlerRegistry
) {
    /**
     * Order matters: we save the PENDING record **before** enqueuing.
     *
     * If we enqueued first, the worker could pick the message up and try to update a record that
     * doesn't exist yet (especially fast in the in-process mock). Saving first means the worker
     * always finds the row. The opposite race — save succeeds but enqueue fails — surfaces as an
     * exception to the caller (HTTP 5xx); the orphan PENDING row is acceptable for the take-home.
     * In production we'd make this transactional ("outbox pattern"): persist + outbox row in one
     * DB tx, then a relay publishes to SQS with at-least-once delivery + idempotency on the worker.
     */
    fun submit(request: TaskRequest): Task {
        require(registry.supports(request.type)) { "Unsupported task type: ${request.type}" }
        val now = Instant.now()
        val task = Task(
            id = UUID.randomUUID(),
            type = request.type,
            payload = request.payload,
            status = TaskStatus.PENDING,
            createdAt = now,
            updatedAt = now
        )
        store.save(task)
        queue.send(TaskMessage(task.id, task.type, task.payload))
        return task
    }

    fun get(id: UUID): Task? = store.get(id)
    fun all(): List<Task> = store.all()
}
