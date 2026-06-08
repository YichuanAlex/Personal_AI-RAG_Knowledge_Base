package com.winning.ihs.agentrt.base.server;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
    * MyBatis 配置类 — 扫描 base.mapper 包下的所有 Mapper 接口
    * 为会话、消息、分享等持久化操作提供数据库访问支持
 */
@Configuration
@MapperScan("com.winning.ihs.agentrt.base.mapper")
public class MyBatisConfig {
}