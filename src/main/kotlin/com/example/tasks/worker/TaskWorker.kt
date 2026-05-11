package com.example.tasks.worker

import com.example.tasks.TaskStore
import com.example.tasks.handlers.HandlerRegistry
import com.example.tasks.model.TaskMessage
import com.example.tasks.model.TaskStatus
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * The "Converter" container in the architecture diagram. Both queue impls (mock + SQS) call
 * [process] — keeping the logic here means we have one code path regardless of transport.
 */
@Component
class TaskWorker(
    private val store: TaskStore,
    private val registry: HandlerRegistry
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * `runCatching` (instead of letting the exception escape) is intentional:
     *   - In SQS mode, throwing would trigger redelivery → eventually DLQ. For *business* failures
     *     (unsupported currency, bad payload) that's wrong: redelivery won't help, and we'd rather
     *     mark the task FAILED so the API caller sees a definitive answer.
     *   - For *infrastructure* failures (store unreachable, OOM) we'd want SQS redelivery. The
     *     current code doesn't distinguish — see README §7 "improvements". A real impl would
     *     classify exceptions and rethrow only the retryable ones.
     */
    fun process(message: TaskMessage) {
        log.info("Processing task {} type={}", message.id, message.type)
        store.update(message.id, TaskStatus.PROCESSING)
        runCatching { registry.handle(message.type, message.payload) }
            .onSuccess { store.update(message.id, TaskStatus.COMPLETED, result = it) }
            .onFailure {
                log.error("Task {} failed", message.id, it)
                store.update(message.id, TaskStatus.FAILED, error = it.message)
            }
    }
}
