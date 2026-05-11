package com.example.tasks

import com.example.tasks.model.TaskMessage

/**
 * Outbound port for dispatching tasks. Two implementations exist behind Spring profiles:
 *  - [com.example.tasks.config.MockTaskQueue] (`local-mock`) — in-process BlockingQueue, zero infra.
 *  - [com.example.tasks.config.SqsTaskQueue]  (`localstack` / `aws`) — Spring Cloud AWS SqsTemplate.
 *
 * Keeping the queue behind an interface lets the rest of the app stay AWS-agnostic and lets the
 * default profile run on Codility / a laptop with no Docker. Receiving lives next to each impl
 * (mock has its own consumer thread; SQS uses an `@SqsListener` in the same config class).
 */
interface TaskQueue {
    fun send(message: TaskMessage)
}
