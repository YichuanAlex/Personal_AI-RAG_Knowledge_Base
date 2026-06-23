package com.winning.ihs.agentic.common.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("com.winning.ihs.agentic.modules.**.mapper")
public class MybatisPlusConfig {
}
