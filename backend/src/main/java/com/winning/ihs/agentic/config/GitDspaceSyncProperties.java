package com.winning.ihs.agentic.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Git 数字空间同步配置 — 启动时在运行目录同级 {@code git_dspace/} 下 clone/pull 远程仓。
 */
@Data
@ConfigurationProperties(prefix = "git.dspace")
public class GitDspaceSyncProperties {

    /** 是否启用同步 */
    private boolean enabled = true;

    /** 目标目录名（相对运行目录的父级），默认 git_dspace */
    private String dir = "git_dspace";

    /** Gitea admin 根 URL，如 http://172.17.1.56:3000/admin */
    private String baseUrl = "http://172.17.1.56:3000/admin";

    private String username = "admin";
    private String password = "winning123";
    private String branch = "main";

    /** 定时同步间隔（毫秒），默认 5 分钟 */
    private long syncIntervalMs = 300_000L;

    private Repo agents = new Repo("agents-repo.git", "agents");
    private Repo system = new Repo("system-repo.git", "system");
    private UserRepo user = new UserRepo("doppel-{usercode}-repo.git", "doppel");

    @Data
    public static class Repo {
        private String path;
        private String local;

        public Repo() {}

        public Repo(String path, String local) {
            this.path = path;
            this.local = local;
        }
    }

    @Data
    public static class UserRepo {
        private String pathTemplate = "doppel-{usercode}-repo.git";
        private String local = "doppel";

        public UserRepo() {}

        public UserRepo(String pathTemplate, String local) {
            this.pathTemplate = pathTemplate;
            this.local = local;
        }
    }

    public String resolveBaseUrl() {
        if (baseUrl == null) {
            return "";
        }
        return baseUrl.replaceAll("/$", "");
    }

    public String agentsUrl() {
        return resolveBaseUrl() + "/" + trimLeadingSlash(agents.getPath());
    }

    public String systemUrl() {
        return resolveBaseUrl() + "/" + trimLeadingSlash(system.getPath());
    }

    public String userUrl(String userCode) {
        String template = user.getPathTemplate();
        if (template == null || template.isBlank()) {
            template = "doppel-{usercode}-repo.git";
        }
        String code = userCode != null ? userCode : "";
        String path = template.replace("{usercode}", code);
        if (path.startsWith("http://") || path.startsWith("https://")) {
            return path;
        }
        return resolveBaseUrl() + "/" + trimLeadingSlash(path);
    }

    private static String trimLeadingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.startsWith("/") ? value.substring(1) : value;
    }
}
