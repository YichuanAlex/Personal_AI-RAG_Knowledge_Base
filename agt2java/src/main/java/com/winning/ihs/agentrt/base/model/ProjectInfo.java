package com.winning.ihs.agentrt.base.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.util.ArrayList;
import java.util.List;

/**
 * 项目完整信息 — 对齐 TS ProjectInfo。
 * JPA Entity（agentrt_project 表）+ 业务 DTO 二合一。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Entity
@Table(name = "agentrt_project")
@SuppressWarnings("unused")
public class ProjectInfo {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String worktree;

    @Column(columnDefinition = "TEXT")
    private String vcs;

    @Column(columnDefinition = "TEXT")
    private String name;

    @Transient
    private Icon icon;

    @Transient
    private Commands commands;

    @Transient
    private TimeInfo time;

    @Transient
    private List<String> sandboxes;

    @Column(name = "icon_url", columnDefinition = "TEXT")
    private String iconUrl;

    @Column(name = "icon_color", columnDefinition = "TEXT")
    private String iconColor;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "time_initialized", columnDefinition = "CHAR(19)")
    private Long timeInitialized;

    /** 对齐 TS 列名 sandboxes（JSON 数组字符串）。 */
    @Column(name = "sandboxes", nullable = false, columnDefinition = "TEXT DEFAULT '[]'")
    private String sandboxesStored;

    @Column(name = "commands", columnDefinition = "TEXT")
    private String commandsRaw;

    public ProjectInfo() { }

    public ProjectInfo(String id, String worktree) {
        this.id = id;
        this.worktree = worktree;
        this.time = new TimeInfo(System.currentTimeMillis(), System.currentTimeMillis());
        this.sandboxes = new ArrayList<>();
        this.sandboxes.add(worktree);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getWorktree() { return worktree; }
    public void setWorktree(String worktree) { this.worktree = worktree; }
    public String getVcs() { return vcs; }
    public void setVcs(String vcs) { this.vcs = vcs; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Icon getIcon() { return icon; }
    public void setIcon(Icon icon) { this.icon = icon; }
    public Commands getCommands() { return commands; }
    public void setCommands(Commands commands) { this.commands = commands; }
    public TimeInfo getTime() { return time; }
    public void setTime(TimeInfo time) { this.time = time; }
    public List<String> getSandboxes() { return sandboxes; }
    public void setSandboxes(List<String> sandboxes) { this.sandboxes = sandboxes; }

    /** Icon — 对齐 TS icon: { url?, override?, color? } */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Icon {
        private String url;
        private String override;
        private String color;

        public Icon() { }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getOverride() { return override; }
        public void setOverride(String override) { this.override = override; }
        public String getColor() { return color; }
        public void setColor(String color) { this.color = color; }
    }

    /** Commands — 对齐 TS commands: { start? } */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Commands {
        private String start;

        public Commands() { }
        public String getStart() { return start; }
        public void setStart(String start) { this.start = start; }
    }

    /** TimeInfo — 对齐 TS time: { created, updated, initialized? } */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class TimeInfo {
        private long created;
        private long updated;
        private Long initialized;

        public TimeInfo() { }
        public TimeInfo(long created, long updated) {
            this.created = created;
            this.updated = updated;
        }
        public long getCreated() { return created; }
        public void setCreated(long created) { this.created = created; }
        public long getUpdated() { return updated; }
        public void setUpdated(long updated) { this.updated = updated; }
        public Long getInitialized() { return initialized; }
        public void setInitialized(Long initialized) { this.initialized = initialized; }
    }
}
