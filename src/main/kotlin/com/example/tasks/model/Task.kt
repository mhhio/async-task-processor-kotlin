package com.example.tasks.model

import com.fasterxml.jackson.annotation.JsonInclude
import java.time.Instant
import java.util.UUID

enum class TaskStatus { PENDING, PROCESSING, COMPLETED, FAILED }

/**
 * Inbound REST DTO. `payload` is `Map<String, Any>` rather than a sealed hierarchy so we can add
 * new task types without touching the controller — handlers parse their own payload shape.
 *
 * Trade-off: we lose compile-time validation of payload fields. In a production system the
 * "task-platform" starter (README §6) would publish a JSON Schema per `type` and validate at the
 * boundary — strong typing where it matters, open-ended where it must be.
 */
data class TaskRequest(
    val type: String,
    val payload: Map<String, Any> = emptyMap()
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class Task(
    val id: UUID,
    val type: String,
    val payload: Map<String, Any>,
    val status: TaskStatus,
    val result: Any? = null,
    val error: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant
)

/**
 * Wire format on the queue. Kept separate from [Task] on purpose: the queue should carry only what
 * the worker needs to do its job, not the full state record (timestamps, status, etc.). Real
 * production envelopes would also include `traceId`, `schemaVersion`, `producer`, `occurredAt`.
 */
data class TaskMessage(
    val id: UUID,
    val type: String,
    val payload: Map<String, Any>
)
