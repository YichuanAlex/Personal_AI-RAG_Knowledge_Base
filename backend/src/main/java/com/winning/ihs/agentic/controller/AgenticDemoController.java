package com.winning.ihs.agentic.controller;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentic.model.DemoItem;
import com.winning.ihs.agentic.service.DemoItemService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Demo CRUD API — 验证 SQLite + REST 集成。
 */
@RestController
@RequestMapping("/agentic/demo")
public class AgenticDemoController {

    private final DemoItemService service;

    public AgenticDemoController(DemoItemService service) {
        this.service = service;
    }

    @GetMapping
    public Result<List<DemoItem>> list() {
        return Result.success(service.list());
    }

    @GetMapping("/{id}")
    public Result<DemoItem> get(@PathVariable Long id) {
        DemoItem item = service.get(id);
        if (item == null) { return Result.error(404, "DemoItem not found"); }
        return Result.success(item);
    }

    @PostMapping
    public Result<DemoItem> create(@RequestBody CreateRequest req) {
        return Result.success(service.create(req.name, req.description));
    }

    @PutMapping("/{id}")
    public Result<DemoItem> update(@PathVariable Long id, @RequestBody UpdateRequest req) {
        DemoItem item = service.update(id, req.name, req.description);
        if (item == null) { return Result.error(404, "DemoItem not found"); }
        return Result.success(item);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        if (!service.delete(id)) { return Result.error(404, "DemoItem not found"); }
        return Result.success();
    }

    public record CreateRequest(String name, String description) {}
    public record UpdateRequest(String name, String description) {}
}
