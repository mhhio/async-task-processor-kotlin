package com.example.tasks.config

import com.example.tasks.TaskQueue
import com.example.tasks.model.TaskMessage
import com.example.tasks.worker.TaskWorker
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * In-process replacement for SQS. Used as the default profile so the project runs on Codility / a
 * laptop with zero infra (no Docker, no AWS credentials).
 *
 * Design choices:
 *  - `LinkedBlockingQueue` (unbounded) — at this scale backpressure is not a concern, and the
 *    submit path stays non-blocking. A real SQS-replacement would be bounded with a reject policy.
 *  - **Single** consumer thread — keeps the demo deterministic and trivially debuggable. SQS
 *    in production would have many consumer threads (configured on `SqsListenerContainerFactory`).
 *  - `isDaemon = true` so the JVM can exit on Ctrl-C without us tracking the thread; `@PreDestroy`
 *    still does an orderly stop for tests/Spring devtools restarts.
 *  - Failures in [TaskWorker.process] are swallowed by the outer `runCatching` — we don't want a
 *    poison message to kill the consumer thread (SQS would just retry; we have no retry, so we
 *    log and move on). The task itself is already marked FAILED inside the worker.
 */
@Component
@Profile("local-mock", "default")
class MockTaskQueue(private val worker: TaskWorker) : TaskQueue {
    private val log = LoggerFactory.getLogger(javaClass)
    private val queue = LinkedBlockingQueue<TaskMessage>()
    @Volatile private var running = true
    private lateinit var consumer: Thread

    @PostConstruct
    fun start() {
        consumer = thread(name = "mock-task-consumer", isDaemon = true) {
            while (running) {
                val msg = try { queue.take() } catch (e: InterruptedException) { break }
                runCatching { worker.process(msg) }
                    .onFailure { log.error("Mock consumer error", it) }
            }
        }
        log.info("Mock task queue started (in-process consumer)")
    }

    @PreDestroy
    fun stop() {
        running = false
        if (::consumer.isInitialized) consumer.interrupt()
    }

    override fun send(message: TaskMessage) {
        queue.put(message)
    }
}
