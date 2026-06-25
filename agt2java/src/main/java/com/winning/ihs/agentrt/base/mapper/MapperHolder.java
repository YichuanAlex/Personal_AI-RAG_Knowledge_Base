package com.winning.ihs.agentrt.base.mapper;

import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;

/**
 * Mapper 持有者 — 存储所有 Spring 管理的 Mapper Bean 的静态引用。
 * 供非 Spring 管理类（如 ChatService 等）通过 MapperHolder.INSTANCE.xxxMapper 访问。
 * <p>
 * 不使用 @Component 注册（@ConditionalOnBean 在 @Component 上不可靠），
 * 而由 {@code AgentRTMyBatisConfiguration} 以 @Bean 方式注册，
 * 确保创建顺序在 DataSource 和 Mapper 之后。
 */
public class MapperHolder {

    /** 全局静态实例 — 由构造方法赋值，Spring @Bean 创建后生效 */
    public static volatile MapperHolder INSTANCE;

    public MapperHolder() { INSTANCE = this; }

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
    @Autowired public DataSource dataSource;

    public DataSource getDataSource() {
        return dataSource;
    }
}