package com.example.tasks

import com.example.tasks.model.TaskRequest
import com.example.tasks.model.TaskStatus
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.time.Duration

@SpringBootTest
@ActiveProfiles("local-mock")
class TaskFlowTest @Autowired constructor(
    private val service: TaskService
) {
    @Test
    fun `currency conversion completes`() {
        val task = service.submit(
            TaskRequest(
                type = "convert_currency",
                payload = mapOf("amount" to 150.00, "fromCurrency" to "EUR", "toCurrency" to "USD")
            )
        )
        await().atMost(Duration.ofSeconds(2)).untilAsserted {
            val t = service.get(task.id)!!
            assertThat(t.status).isEqualTo(TaskStatus.COMPLETED)
            assertThat(t.result).isNotNull()
        }
    }

    @Test
    fun `interest calculation completes`() {
        val task = service.submit(
            TaskRequest(
                type = "calculate_interest",
                payload = mapOf("principal" to 1000.00, "annualRate" to 0.015, "days" to 90)
            )
        )
        await().atMost(Duration.ofSeconds(2)).untilAsserted {
            val t = service.get(task.id)!!
            assertThat(t.status).isEqualTo(TaskStatus.COMPLETED)
        }
    }

    @Test
    fun `unknown task type rejected`() {
        try {
            service.submit(TaskRequest(type = "nope", payload = emptyMap()))
            assert(false) { "expected IAE" }
        } catch (e: IllegalArgumentException) {
            assertThat(e.message).contains("Unsupported")
        }
    }
}
