package com.winning.ihs.agentrt.core.interact;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 文件型交互请求存储 — 对应 TS FileInteractStore.ts 1:1。
 *
 * 使用 Storage.write/read/remove 存储数据，key 格式为 ["interact", sessionID, requestID]。
 * 确保交互数据与会话/消息/片段/待办数据共享同一存储根目录。
 */
public class FileInteractStore implements InteractStore {

    private static final Logger log = LoggerFactory.getLogger(FileInteractStore.class);
    private static final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule());

    /** null 表示使用全局 Storage；非 null 时写入独立 data 根（测试隔离） */
    private final Path dataRoot;

    public FileInteractStore() {
        this.dataRoot = null;
    }

    /** 测试用 — 将 interact 数据写入指定 data 根目录，不污染全局 Storage */
    public FileInteractStore(Path dataRoot) {
        this.dataRoot = dataRoot != null ? dataRoot.normalize() : null;
    }

    @Override
    public void create(InteractRequest req) {
        write(new String[]{"interact", req.getSessionID(), req.getRequestID()}, req);
    }

    @Override
    public boolean update(String requestID, String status, Map<String, Object> replyData, Long repliedAt) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return false;
        try {
            InteractRequest req = read(
                    new String[]{"interact", sessionID, requestID}, InteractRequest.class);
            if (!"pending".equals(req.getStatus())) return false;
            req.setStatus(status);
            if (replyData != null) req.setReplyData(replyData);
            if (repliedAt != null) req.setRepliedAt(repliedAt);
            write(new String[]{"interact", sessionID, requestID}, req);
            return true;
        } catch (Storage.NotFoundError e) {
            return false;
        }
    }

    @Override
    public InteractRequest get(String requestID) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return null;
        try {
            return read(new String[]{"interact", sessionID, requestID}, InteractRequest.class);
        } catch (Storage.NotFoundError e) {
            return null;
        }
    }

    @Override
    public List<InteractRequest> listBySession(String sessionID) {
        List<InteractRequest> results = new ArrayList<>();
        for (String[] key : list(new String[]{"interact", sessionID})) {
            try {
                InteractRequest req = read(key, InteractRequest.class);
                if ("pending".equals(req.getStatus())) results.add(req);
            } catch (Storage.NotFoundError ignored) {}
        }
        return results;
    }

    @Override
    public List<InteractRequest> listPending() {
        List<InteractRequest> results = new ArrayList<>();
        for (String[] key : list(new String[]{"interact"})) {
            if (key.length >= 3) {
                try {
                    InteractRequest req = read(key, InteractRequest.class);
                    if ("pending".equals(req.getStatus())) results.add(req);
                } catch (Storage.NotFoundError ignored) {}
            }
        }
        return results;
    }

    @Override
    public void remove(String requestID) {
        String sessionID = findSessionByRequestID(requestID);
        if (sessionID == null) return;
        removeKey(new String[]{"interact", sessionID, requestID});
    }

    private String findSessionByRequestID(String requestID) {
        for (String[] key : list(new String[]{"interact"})) {
            if (key.length >= 3 && key[2].equals(requestID)) {
                return key[1];
            }
        }
        return null;
    }

    private <T> void write(String[] key, T content) {
        if (dataRoot == null) {
            Storage.write(key, content);
            return;
        }
        Path target = resolveKey(dataRoot, key);
        try {
            Files.createDirectories(target.getParent());
            String json = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(content);
            Files.writeString(target, json);
        } catch (IOException e) {
            log.error("FileInteractStore write failed: key={} error={}", String.join("/", key), e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T read(String[] key, Class<T> type) {
        if (dataRoot == null) {
            return Storage.read(key, type);
        }
        Path target = resolveKey(dataRoot, key);
        try {
            String content = Files.readString(target);
            if (type == String.class) return (T) content;
            return mapper.readValue(content, type);
        } catch (IOException e) {
            throw new Storage.NotFoundError("Resource not found: " + target.toAbsolutePath());
        }
    }

    private void removeKey(String[] key) {
        if (dataRoot == null) {
            Storage.remove(key);
            return;
        }
        try {
            Files.deleteIfExists(resolveKey(dataRoot, key));
        } catch (IOException e) {
            log.warn("FileInteractStore remove failed: key={} error={}", String.join("/", key), e.getMessage());
        }
    }

    private List<String[]> list(String[] prefix) {
        if (dataRoot == null) {
            return Storage.list(prefix);
        }
        Path base = dataRoot;
        for (String p : prefix) {
            base = base.resolve(p);
        }
        List<String[]> result = new ArrayList<>();
        try {
            if (!Files.exists(base)) return result;
            Files.walk(base)
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".json"))
                    .forEach(p -> {
                        Path relative = dataRoot.relativize(p);
                        String pathStr = relative.toString();
                        String withoutExt = pathStr.substring(0, pathStr.length() - 5);
                        result.add(withoutExt.split(File.separator.replace("\\", "\\\\")));
                    });
            result.sort(Comparator.comparing(a -> String.join("/", a)));
        } catch (IOException e) {
            log.warn("FileInteractStore list failed: prefix={} error={}", String.join("/", prefix), e.getMessage());
        }
        return result;
    }

    private static Path resolveKey(Path root, String[] key) {
        Path p = root;
        for (String segment : key) {
            p = p.resolve(segment);
        }
        return Path.of(p + ".json");
    }
}
