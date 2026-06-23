package com.winning.ihs.agentrt.base.mapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * Mapper 持有者 — 存储所有 Spring 管理的 Mapper Bean 的静态引用。
 * 供非 Spring 管理类（如 ChatService 等）通过 MapperHolder.INSTANCE.xxxMapper 访问。
 */
@Component
@ConditionalOnBean(name = "agentrtDataSource")
public class MapperHolder {

    public MapperHolder() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile MapperHolder INSTANCE;

    @Autowired public SessionMapper sessionMapper;
    @Autowired public ShareMapper shareMapper;
    @Autowired public MemoryMapper memoryMapper;
    @Autowired public JobLogMapper jobLogMapper;
    @Autowired public JobDefMapper jobDefMapper;
    @Autowired public JobTodoMapper jobTodoMapper;
    @Autowired public JobLeaderMapper jobLeaderMapper;
    @Autowired public JobInstanceMapper jobInstanceMapper;
    @Autowired public MessageMapper messageMapper;
    @Autowired public TodoMapper todoMapper;
    @Autowired public ProjectMapper projectMapper;
    @Autowired public UserMapper userMapper;
    @Autowired public PermissionMapper permissionMapper;
    @Autowired public AdminGrantMapper adminGrantMapper;
    @Autowired public LoginLogMapper loginLogMapper;
    @Autowired public CompactMapper compactMapper;
    @Autowired public MigrationMapper migrationMapper;
    @Autowired public DataSource dataSource;

    public DataSource getDataSource() {
        return dataSource;
    }
}