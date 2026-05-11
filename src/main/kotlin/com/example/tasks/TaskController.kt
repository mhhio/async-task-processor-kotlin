package com.example.tasks

import com.example.tasks.model.Task
import com.example.tasks.model.TaskRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/tasks")
class TaskController(private val service: TaskService) {

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun submit(@RequestBody request: TaskRequest): Task = service.submit(request)

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): ResponseEntity<Task> =
        service.get(id)?.let { ResponseEntity.ok(it) } ?: ResponseEntity.notFound().build()

    @GetMapping
    fun all(): List<Task> = service.all()
}
