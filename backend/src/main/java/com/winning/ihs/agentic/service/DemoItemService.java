package com.winning.ihs.agentic.service;

import com.winning.ihs.agentic.mapper.DemoItemMapper;
import com.winning.ihs.agentic.model.DemoItem;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Demo 服务层 — 管理 DemoItem CRUD。
 */
@Service
public class DemoItemService {

    private final DemoItemMapper mapper;

    public DemoItemService(DemoItemMapper mapper) {
        this.mapper = mapper;
    }

    public List<DemoItem> list() {
        return mapper.findAll();
    }

    public DemoItem get(Long id) {
        return mapper.findById(id);
    }

    public DemoItem create(String name, String description) {
        DemoItem item = new DemoItem();
        item.setName(name);
        item.setDescription(description);
        item.setCreatedAt(LocalDateTime.now());
        mapper.insert(item);
        return item;
    }

    public DemoItem update(Long id, String name, String description) {
        DemoItem item = mapper.findById(id);
        if (item == null) { return null; }
        item.setName(name);
        item.setDescription(description);
        mapper.update(item);
        return item;
    }

    public boolean delete(Long id) {
        return mapper.deleteById(id) > 0;
    }
}
