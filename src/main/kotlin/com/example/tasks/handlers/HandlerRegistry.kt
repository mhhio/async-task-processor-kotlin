package com.example.tasks.handlers

import org.springframework.stereotype.Component

/**
 * Auto-discovery dispatcher. Spring injects every `TaskHandler` bean on the classpath, so adding a
 * new task type is a single file: implement `TaskHandler`, annotate with `@Component`, done.
 *
 * This is the SPI seam we'd publish from a shared "task-platform" starter (see README §6) — an
 * `@TaskHandler("type")` annotation on top of this would let teams skip even the `@Component`.
 */
@Component
class HandlerRegistry(handlers: List<TaskHandler>) {
    private val byType = handlers.associateBy { it.type }

    fun supports(type: String): Boolean = byType.containsKey(type)

    fun handle(type: String, payload: Map<String, Any>): Any {
        val handler = byType[type] ?: error("No handler for type: $type")
        return handler.handle(payload)
    }
}
