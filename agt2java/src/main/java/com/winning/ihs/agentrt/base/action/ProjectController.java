package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.agtdto.ProjectUpdateRequest;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.model.ProjectInfo;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.base.service.ProjectService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
    * Project 路由 — 纯项目 CRUD
    * 端点:
    * - GET /project           — 项目列表
    * - GET /project/current   — 当前项目
    * - PATCH /project/{id}    — 更新项目
 */
@RestController
@RequestMapping("/project")
public class ProjectController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(ProjectController.class);

    /**
        * GET / — 列出所有项目
     */
    @GetMapping
    public Result<List<ProjectInfo>> listProjects() {
        return Result.success(ProjectService.INSTANCE.listProjects());
    }

    /**
        * GET /current — 获取当前项目
        * 基于 Instance.directory() 查找当前工作目录对应的项目
     */
    @GetMapping("/current")
    public Result<ProjectInfo> currentProject() {
        String directory = Instance.directory();
        if (directory == null) {
            return Result.error(404, "No current project directory");
        }

        // 从 Storage 中查找 worktree 或 sandboxes 包含当前目录的项目
        List<ProjectInfo> all = ProjectService.INSTANCE.listProjects();
        for (ProjectInfo project : all) {
            if (project.getWorktree() != null && project.getWorktree().equals(directory)) {
                return Result.success(project);
            }
            if (project.getSandboxes() != null && project.getSandboxes().contains(directory)) {
                return Result.success(project);
            }
        }

        // 未找到则自动创建（确保当前工作目录有对应的项目记录）
        String projectId = directory.replace("/", "_").replace("\\", "_");
        ProjectInfo created = ProjectService.INSTANCE.ensureProject(projectId, directory);
        return Result.success(created);
    }

    /**
        * PATCH /{projectID} — 更新项目
        * 支持 name, icon, commands 字段更新
     */
    @PatchMapping("/{projectID}")
    public Result<ProjectInfo> updateProject(
            @PathVariable String projectID,
            @RequestBody ProjectUpdateRequest request) {
        log.info("Project update: id={}, name={}", projectID, request.getName());

        try {
            ProjectInfo info = ProjectService.INSTANCE.getProject(projectID);
            if (info == null) {
                return Result.error(404, "Project not found: " + projectID);
            }

            // 更新项目字段
            if (request.getName() != null) info.setName(request.getName());
            if (request.getIcon() != null) info.setIcon(request.getIcon());
            if (request.getCommands() != null) info.setCommands(request.getCommands());
            info.getTime().setUpdated(System.currentTimeMillis());

            // 持久化写入 Storage
            Storage.write(new String[]{"project", projectID}, info);

            // 广播项目更新事件通知前端
            GlobalBus.INSTANCE.broadcast("project.updated", Map.of("projectId", projectID));

            return Result.success(info);
        } catch (Exception e) {
            log.warn("Project update failed: {}", e.getMessage());
            return Result.error("Project update failed: " + e.getMessage());
        }
    }
}