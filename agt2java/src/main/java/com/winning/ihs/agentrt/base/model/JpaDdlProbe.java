package com.winning.ihs.agentrt.base.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
    * JPA DDL 探针表：用于验证 ddl-auto=update 是否正常创建基础表结构
    * 不依赖 pgvector 等扩展，便于排查自动建表链路问题
 */
@Entity
@Table(name = "agentrt_jpa_probe")
public class JpaDdlProbe {

    @Id
    @Column(columnDefinition = "TEXT")
    private String id;

    @Column(name = "label", columnDefinition = "TEXT")
    private String label;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
}
