package com.winning.ihs.agentrt.base.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import com.winning.ihs.agentrt.base.model.ProjectInfo;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * 项目元数据持久化服务 — 对齐 TS project/Project.ts。
 * standalone → 读写 Storage 文件；cluster → 读写 agentrt_project 表。
 */
@Service
public class ProjectService {

    public ProjectService() { INSTANCE = this; }
    public static volatile ProjectService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ProjectService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public ProjectInfo ensureProject(String projectId, String directory) {
        if (Storage.isStandalone()) {
            return ensureProjectFile(projectId, directory);
        }
        return ensureProjectDb(projectId, directory);
    }

    public ProjectInfo getProject(String projectId) {
        if (Storage.isStandalone()) {
            try {
                return Storage.read(new String[]{"project", projectId}, ProjectInfo.class);
            } catch (Storage.NotFoundError e) {
                return null;
            }
        }
        return getProjectFromDb(projectId);
    }

    public List<ProjectInfo> listProjects() {
        if (Storage.isStandalone()) {
            List<String[]> keys = Storage.list(new String[]{"project"});
            return keys.stream()
                    .map(k -> { try { return Storage.read(k, ProjectInfo.class); } catch (Storage.NotFoundError e) { return null; } })
                    .filter(p -> p != null)
                    .toList();
        }
        return listProjectsFromDb();
    }

    public ProjectInfo updateProject(String projectId, String name,
                                                     ProjectInfo.Icon icon,
                                                     ProjectInfo.Commands commands) {
        ProjectInfo info = getProject(projectId);
        if (info == null) return null;
        if (name != null) info.setName(name);
        if (icon != null) info.setIcon(icon);
        if (commands != null) info.setCommands(commands);
        if (info.getTime() != null) info.getTime().setUpdated(System.currentTimeMillis());

        if (Storage.isStandalone()) {
            Storage.write(new String[]{"project", projectId}, info);
        } else {
            updateProjectInDb(info);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"project", projectId}, info);
            }
        }
        log.info("Project updated: {}", projectId);
        return info;
    }

    // ===== standalone 文件路径 =====

    private ProjectInfo ensureProjectFile(String projectId, String directory) {
        try {
            ProjectInfo existing = Storage.read(new String[]{"project", projectId}, ProjectInfo.class);
            if (existing.getSandboxes() == null) existing.setSandboxes(new ArrayList<>());
            if (directory != null && !existing.getSandboxes().contains(directory)) {
                existing.getSandboxes().add(directory);
            }
            if (existing.getTime() != null) existing.getTime().setUpdated(System.currentTimeMillis());
            Storage.write(new String[]{"project", projectId}, existing);
            return existing;
        } catch (Storage.NotFoundError e) {
            // not found, create
        }
        ProjectInfo info = new ProjectInfo(projectId, directory);
        Storage.write(new String[]{"project", projectId}, info);
        log.info("Project created in Storage: {}", projectId);
        return info;
    }

    // ===== cluster DB 路径 =====

    private ProjectInfo ensureProjectDb(String projectId, String directory) {
        ProjectInfo existing = getProjectFromDb(projectId);
        long now = System.currentTimeMillis();
        if (existing != null) {
            if (existing.getSandboxes() == null) existing.setSandboxes(new ArrayList<>());
            if (directory != null && !existing.getSandboxes().contains(directory)) {
                existing.getSandboxes().add(directory);
            }
            if (existing.getTime() == null) existing.setTime(new ProjectInfo.TimeInfo(now, now));
            else existing.getTime().setUpdated(now);
            updateProjectInDb(existing);
            if (Storage.shouldWriteSessionToDisk()) {
                Storage.write(new String[]{"project", projectId}, existing);
            }
            return existing;
        }
        ProjectInfo info = new ProjectInfo(projectId, directory);
        insertProjectToDb(info);
        if (Storage.shouldWriteSessionToDisk()) {
            Storage.write(new String[]{"project", projectId}, info);
        }
        log.info("Project created in DB: {}", projectId);
        return info;
    }

    private void insertProjectToDb(ProjectInfo info) {
        try {
            MapperHolder.INSTANCE.projectMapper.insert(
                    info.getId(), info.getWorktree(), info.getVcs(), info.getName(),
                    info.getIcon() != null ? info.getIcon().getUrl() : null,
                    info.getIcon() != null ? info.getIcon().getColor() : null,
                    info.getTime() != null ? info.getTime().getCreated() : System.currentTimeMillis(),
                    info.getTime() != null ? info.getTime().getUpdated() : System.currentTimeMillis(),
                    info.getTime() != null ? info.getTime().getInitialized() : null,
                    JSON.writeValueAsString(info.getSandboxes() != null ? info.getSandboxes() : List.of()),
                    info.getCommands() != null ? JSON.writeValueAsString(info.getCommands()) : null
            );
        } catch (Exception e) {
            log.error("insert project failed: {}", e.getMessage());
        }
    }

    private void updateProjectInDb(ProjectInfo info) {
        try {
            MapperHolder.INSTANCE.projectMapper.update(
                    info.getId(), info.getWorktree(), info.getVcs(), info.getName(),
                    info.getIcon() != null ? info.getIcon().getUrl() : null,
                    info.getIcon() != null ? info.getIcon().getColor() : null,
                    info.getTime() != null ? info.getTime().getUpdated() : System.currentTimeMillis(),
                    info.getTime() != null ? info.getTime().getInitialized() : null,
                    JSON.writeValueAsString(info.getSandboxes() != null ? info.getSandboxes() : List.of()),
                    info.getCommands() != null ? JSON.writeValueAsString(info.getCommands()) : null
            );
        } catch (Exception e) {
            log.error("update project failed: {}", e.getMessage());
        }
    }

    private ProjectInfo getProjectFromDb(String projectId) {
        Map<String, Object> row = MapperHolder.INSTANCE.projectMapper.getById(projectId);
        if (row == null) return null;
        return mapRowToProject(row);
    }

    private List<ProjectInfo> listProjectsFromDb() {
        List<Map<String, Object>> rows = MapperHolder.INSTANCE.projectMapper.listAll();
        List<ProjectInfo> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            list.add(mapRowToProject(row));
        }
        return list;
    }

    private ProjectInfo mapRowToProject(Map<String, Object> row) {
        ProjectInfo info = new ProjectInfo();
        info.setId((String) row.get("id"));
        info.setWorktree((String) row.get("worktree"));
        info.setVcs((String) row.get("vcs"));
        info.setName((String) row.get("name"));

        String iconUrl = (String) row.get("icon_url");
        String iconColor = (String) row.get("icon_color");
        if (iconUrl != null || iconColor != null) {
            ProjectInfo.Icon icon = new ProjectInfo.Icon();
            icon.setUrl(iconUrl);
            icon.setColor(iconColor);
            info.setIcon(icon);
        }

        ProjectInfo.TimeInfo time = new ProjectInfo.TimeInfo();
        time.setCreated(parseTime(row.get("created_at")));
        time.setUpdated(parseTime(row.get("updated_at")));
        Long initialized = parseTimeNullable(row.get("time_initialized"));
        if (initialized != null) {
            time.setInitialized(initialized);
        }
        info.setTime(time);

        String sandboxes = (String) row.get("sandboxes");
        if (sandboxes != null && !sandboxes.isBlank()) {
            try { info.setSandboxes(JSON.readValue(sandboxes, new TypeReference<List<String>>() {})); }
            catch (Exception e) { info.setSandboxes(new ArrayList<>()); }
        } else {
            info.setSandboxes(new ArrayList<>());
        }

        String commands = (String) row.get("commands");
        if (commands != null && !commands.isBlank()) {
            try { info.setCommands(JSON.readValue(commands, ProjectInfo.Commands.class)); }
            catch (Exception ignored) {}
        }
        return info;
    }

    private static long parseTime(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s) {
            Long parsed = AgentRtTime.parse(s);
            return parsed != null ? parsed : 0L;
        }
        return 0L;
    }

    private static Long parseTimeNullable(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s) {
            return AgentRtTime.parse(s);
        }
        return null;
    }
}
