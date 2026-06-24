package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Job HTTP Controller — 委托 {@link JobApi} 执行所有操作，DB 和 Disk 模式均可使用。
 *
 * <p>原条件 {@code store=db} 已移除，改为仅依赖 {@code agentrt.job.enabled=true}。
 * JobApi 的两种实现（JobApiImpl / DiskJobApiImpl）通过 Spring 条件注解互斥保证只有一个生效。</p>
 */
@RestController
@RequestMapping("/job")
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class JobController {

    @GetMapping("/defs")
    public List<JobDef> listDefs(@RequestParam(required = false) String scope) {
        return JobApiHolder.INSTANCE.listDefs(scope);
    }

    @GetMapping("/todos")
    public ResponseEntity<JobTodo> getTodo(@RequestParam String id) {
        JobTodo todo = JobApiHolder.INSTANCE.getTodoById(id);
        return todo != null ? ResponseEntity.ok(todo) : ResponseEntity.notFound().build();
    }

    @PostMapping("/trigger")
    public ResponseEntity<Map<String, String>> trigger(@RequestBody Map<String, String> body) {
        String jobKey = body.get("jobKey");
        if (jobKey == null || jobKey.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        try {
            String todoId = JobApiHolder.INSTANCE.trigger(jobKey);
            return ResponseEntity.status(201).body(Map.of("todoId", todoId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/todo/{id}/kill")
    public ResponseEntity<Void> kill(@PathVariable String id) {
        boolean killed = JobApiHolder.INSTANCE.killTodo(id);
        return killed ? ResponseEntity.ok().build() : ResponseEntity.notFound().build();
    }
}
