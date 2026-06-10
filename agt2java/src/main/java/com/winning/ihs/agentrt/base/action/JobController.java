package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.job.config.JobProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/job")
@ConditionalOnExpression(
        "'${agentrt.job.enabled:false}' == 'true' && "
                + "('${agentrt.deployment:cluster}' == 'cluster' || '${agentrt.deployment.mode:}' == 'cluster')")
public class JobController {

    private final JobDefMapper defMapper;
    private final JobTodoMapper todoMapper;
    private final JobProperties properties;

    public JobController(JobDefMapper defMapper, JobTodoMapper todoMapper, JobProperties properties) {
        this.defMapper = defMapper;
        this.todoMapper = todoMapper;
        this.properties = properties;
    }

    @GetMapping("/defs")
    public List<JobDef> listDefs(@RequestParam(required = false) String scope) {
        long horizon = System.currentTimeMillis() + 365L * 86_400_000L;
        List<JobDef> defs = defMapper.listDue(horizon, 500);
        if (scope != null && !scope.isBlank()) {
            return defs.stream().filter(d -> scope.equals(d.getScope())).toList();
        }
        return defs;
    }

    @GetMapping("/todos")
    public ResponseEntity<JobTodo> getTodo(@RequestParam String id) {
        JobTodo todo = todoMapper.getById(id);
        return todo != null ? ResponseEntity.ok(todo) : ResponseEntity.notFound().build();
    }

    @PostMapping("/trigger")
    public ResponseEntity<Map<String, String>> trigger(@RequestBody Map<String, String> body) {
        String jobKey = body.get("jobKey");
        if (jobKey == null || jobKey.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        JobDef def = defMapper.getByKey(jobKey);
        if (def == null || def.getEnabled() != 1) {
            return ResponseEntity.notFound().build();
        }
        JobTodo todo = new JobTodo();
        todo.setId("job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 26));
        todo.setJobKey(jobKey);
        todo.setFireAt(System.currentTimeMillis());
        todo.setStatus("pending");
        todo.setTriggerMode("manual");
        todo.setAttempt(1);
        todo.setShardIndex(0);
        todo.setShardTotal(1);
        todo.setParamsSnapshot(def.getParamsJson());
        todo.setCreatedAt(System.currentTimeMillis());
        todoMapper.insert(todo);
        return ResponseEntity.status(201).body(Map.of("todoId", todo.getId()));
    }

    @PostMapping("/todo/{id}/kill")
    public ResponseEntity<Void> kill(@PathVariable String id) {
        JobTodo todo = todoMapper.getById(id);
        if (todo == null) {
            return ResponseEntity.notFound().build();
        }
        todoMapper.updateStatus(id, "killed");
        return ResponseEntity.ok().build();
    }
}
