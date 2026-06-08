package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.*;

/**
    * 用户模型 — 对应 agentrt_user 表
 */
@Entity
@Table(name = "agentrt_user", indexes = {
        @Index(name = "idx_agentrt_user_pmis_id", columnList = "pmis_id"),
        @Index(name = "idx_agentrt_user_employee_code", columnList = "employee_code"),
        @Index(name = "idx_agentrt_user_source", columnList = "source")
})
public class User {
    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(nullable = false, unique = true, columnDefinition = "TEXT")
    private String username;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String password;

    @Column(name = "display_name", columnDefinition = "TEXT")
    private String displayName;

    @Column(nullable = false, columnDefinition = "TEXT DEFAULT 'user'")
    private String role;

    @Column(nullable = false)
    private Integer status;

    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private Long updatedAt;

    @Column(name = "pmis_id", columnDefinition = "TEXT")
    private String pmisId;

    @Column(columnDefinition = "TEXT DEFAULT 'local'")
    private String source;

    @Column(name = "employee_code", columnDefinition = "TEXT")
    private String employeeCode;

    @Column(columnDefinition = "TEXT")
    private String email;

    @Column(columnDefinition = "TEXT")
    private String phone;

    @Column(name = "dept_id", columnDefinition = "TEXT")
    private String deptId;

    @Column(name = "dept_name", columnDefinition = "TEXT")
    private String deptName;

    public User() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Long getCreatedAt() { return createdAt; }
    public void setCreatedAt(Long createdAt) { this.createdAt = createdAt; }
    public Long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Long updatedAt) { this.updatedAt = updatedAt; }
    public String getPmisId() { return pmisId; }
    public void setPmisId(String pmisId) { this.pmisId = pmisId; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getEmployeeCode() { return employeeCode; }
    public void setEmployeeCode(String employeeCode) { this.employeeCode = employeeCode; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getDeptId() { return deptId; }
    public void setDeptId(String deptId) { this.deptId = deptId; }
    public String getDeptName() { return deptName; }
    public void setDeptName(String deptName) { this.deptName = deptName; }
}
