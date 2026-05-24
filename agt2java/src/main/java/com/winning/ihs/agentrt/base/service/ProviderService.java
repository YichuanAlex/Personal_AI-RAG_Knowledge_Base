package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * Provider 服务 — 管理 LLM 供应商的查询，包括列出供应商、获取供应商信息、baseURL 和 apiKey。
 */
@Service
public class ProviderService {

    /** Spring 构造后设置静态实例 */
    public ProviderService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile ProviderService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ProviderService.class);


    /** 列出所有已启用的供应商及其模型信息 */
    public List<ProviderInfo> listProviders() {
        List<ProviderInfo> providers = new ArrayList<>();
        for (String providerId : AgentRTProp.INSTANCE.getEnabledProviders()) {
            ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
            if (config != null) {
                ProviderInfo info = new ProviderInfo();
                info.id = providerId;
                info.name = config.getName();
                info.models = config.getModels().entrySet().stream()
                        .map(e -> new ProviderInfo.ModelInfo(e.getKey(), e.getValue().getId(), e.getValue().getName()))
                        .toList();
                providers.add(info);
            }
        }
        return providers;
    }


    /** 获取单个供应商的信息 */
    public ProviderInfo getProvider(String providerId) {
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config == null) return null;
        ProviderInfo info = new ProviderInfo();
        info.id = providerId;
        info.name = config.getName();
        info.models = config.getModels().entrySet().stream()
                .map(e -> new ProviderInfo.ModelInfo(e.getKey(), e.getValue().getId(), e.getValue().getName()))
                .toList();
        return info;
    }

    /** 获取供应商的 base URL */
    public String getBaseURL(String providerId) {
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config != null && config.getOptions().containsKey("baseURL")) {
            return config.getOptions().get("baseURL");
        }
        return null;
    }

    /** 获取供应商的 apiKey */
    public String getApiKey(String providerId) {
        ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
        if (config != null && config.getOptions().containsKey("apiKey")) {
            return config.getOptions().get("apiKey");
        }
        return null;
    }

    /** 供应商信息数据类 */
    public static class ProviderInfo {
        public String id; // 供应商 ID
        public String name; // 供应商名称
        public List<ModelInfo> models = List.of(); // 该供应商支持的模型列表
        public boolean connected = true; // 是否已连接

        /** 模型信息数据类 */
        public static class ModelInfo {
            public String key; // 模型配置键名
            public String id; // 模型标识
            public String name; // 模型显示名称

            public ModelInfo(String key, String id, String name) {
                this.key = key;
                this.id = id;
                this.name = name;
            }
        

        public ModelInfo() { }

        public ModelInfo(String key) {
            this.key = key;
        }

        public String getKey() { return this.key; }

        public void setKey(String key) { this.key = key; }
}
    

        public ProviderInfo() { }

        public ProviderInfo(String id) {
            this.id = id;
        }

        public String getId() { return this.id; }

        public void setId(String id) { this.id = id; }
}
}