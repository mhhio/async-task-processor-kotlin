package com.example.tasks.config

import com.example.tasks.TaskQueue
import com.example.tasks.model.TaskMessage
import com.example.tasks.worker.TaskWorker
import io.awspring.cloud.sqs.annotation.SqsListener
import io.awspring.cloud.sqs.operations.SqsTemplate
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.sqs.SqsAsyncClient
import java.net.URI

/**
 * Real-AWS / LocalStack wiring. Three beans here, all profile-gated so they never load in
 * `local-mock`:
 *
 *  1. `localStackSqsClient` — only on the `localstack` profile. We override the SDK's endpoint to
 *     hit `http://localhost:4566` and supply dummy credentials. On the `aws` profile we let
 *     Spring Cloud AWS build the default `SqsAsyncClient` from the standard provider chain
 *     (instance role / IRSA / env vars / `~/.aws/credentials`) — never hard-code keys.
 *  2. [SqsTaskQueue] — the `TaskQueue` impl that wraps `SqsTemplate`.
 *  3. [SqsTaskListener] — `@SqsListener` bean. Spring Cloud AWS spins up a listener container
 *     bound to the queue name; the SDK polls SQS in the background and invokes [receive] per
 *     message. Visibility timeout, ack-on-success and DLQ-on-failure are handled by SQS itself.
 */
@Configuration
@Profile("localstack", "aws")
class SqsQueueConfig {

    @Bean
    @Profile("localstack")
    fun localStackSqsClient(
        @Value("\${app.aws.endpoint:http://localhost:4566}") endpoint: String,
        @Value("\${app.aws.region:us-east-1}") region: String
    ): SqsAsyncClient = SqsAsyncClient.builder()
        .endpointOverride(URI.create(endpoint))
        .region(Region.of(region))
        // Dummy creds — LocalStack accepts any non-empty values. Real AWS uses the default chain.
        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
        .build()
}

@Component
@Profile("localstack", "aws")
class SqsTaskQueue(
    private val template: SqsTemplate,
    @Value("\${app.queue.name}") private val queueName: String
) : TaskQueue {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun send(message: TaskMessage) {
        log.debug("Sending task {} to {}", message.id, queueName)
        template.send(queueName, message)
    }
}

@Component
@Profile("localstack", "aws")
class SqsTaskListener(private val worker: TaskWorker) {

    /**
     * Spring Cloud AWS deserializes the SQS message body to [TaskMessage] via Jackson before
     * calling this method. Returning normally → the message is acked (deleted from the queue).
     * Throwing → SQS redelivers up to `maxReceiveCount` times, then sends to the DLQ.
     *
     * We intentionally let [TaskWorker.process] swallow business-logic failures (FAILED status)
     * and only let infra errors bubble up — see the comment on [TaskWorker.process] for why.
     */
    @SqsListener("\${app.queue.name}")
    fun receive(message: TaskMessage) {
        worker.process(message)
    }
}
