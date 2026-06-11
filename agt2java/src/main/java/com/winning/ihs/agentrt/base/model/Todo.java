package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.Objects;

/**
 * Todo 模型 — 对应 agentrt_todo 表，1:1 镜像 TS TodoTable。
 */
@Entity
@Table(name = "agentrt_todo", indexes = {
        @Index(name = "idx_agentrt_todo_session", columnList = "session_id"),
        @Index(name = "idx_agentrt_todo_id", columnList = "id")
})
@IdClass(Todo.TodoId.class)
public class Todo {
    @Column(name = "id", columnDefinition = "TEXT")
    private String id;

    @Id
    @Column(name = "session_id", nullable = false, columnDefinition = "TEXT")
    private String sessionId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String status;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String priority;

    @Column(name = "source", columnDefinition = "TEXT")
    private String source;

    @Id
    @Column(nullable = false)
    private Integer position;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    public Todo() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }

    public static class TodoId implements Serializable {
        private String sessionId;
        private Integer position;
        public TodoId() {}
        public TodoId(String sessionId, Integer position) { this.sessionId = sessionId; this.position = position; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            TodoId todoId = (TodoId) o;
            return Objects.equals(sessionId, todoId.sessionId) && Objects.equals(position, todoId.position);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sessionId, position);
        }
    }
}
