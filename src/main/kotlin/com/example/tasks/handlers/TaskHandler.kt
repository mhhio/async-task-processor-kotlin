package com.example.tasks.handlers

/**
 * SPI for task processors. One implementation per `type`. Implementations are auto-discovered by
 * [com.example.tasks.handlers.HandlerRegistry] — no manual registration, no central switch
 * statement to maintain.
 */
interface TaskHandler {
    /** Discriminator from `TaskRequest.type`. Must be unique across all handler beans. */
    val type: String

    /**
     * Run the task. Returning a value → COMPLETED with that value as `result`. Throwing → FAILED
     * (the worker catches; see [com.example.tasks.worker.TaskWorker.process] for the rationale on
     * which exceptions should bubble up to trigger SQS redelivery vs. being swallowed).
     */
    fun handle(payload: Map<String, Any>): Any
}
