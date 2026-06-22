package com.winning.ihs.agentic.modules.a2ui.service;

import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.a2ui.entity.A2uiTemplateEntity;
import com.winning.ihs.agentic.modules.a2ui.entity.A2uiTemplateVersionEntity;
import com.winning.ihs.agentic.modules.a2ui.entity.AgentA2uiBindingEntity;
import com.winning.ihs.agentic.modules.a2ui.entity.AvatarA2uiBindingEntity;
import com.winning.ihs.agentic.modules.a2ui.mapper.A2uiMapper;
import com.winning.ihs.agentic.modules.a2ui.mapper.A2uiVersionMapper;
import com.winning.ihs.agentic.modules.a2ui.mapper.AgentA2uiBindingMapper;
import com.winning.ihs.agentic.modules.a2ui.mapper.AvatarA2uiBindingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class A2uiService {

    private final A2uiMapper a2uiMapper;
    private final A2uiVersionMapper a2uiVersionMapper;
    private final AgentA2uiBindingMapper agentA2uiBindingMapper;
    private final AvatarA2uiBindingMapper avatarA2uiBindingMapper;

    public static final int DRAFT = 0;
    public static final int PUBLISHED = 1;
    public static final int DISABLED = 3;

    // ---- Template CRUD ----

    public PageResponse<Map<String, Object>> list(String keyword, Integer templateStatus,
                                                   Integer riskLevel, String visibilityScope,
                                                   String resourceScope, String category,
                                                   int page, int size) {
        int safeSize = Math.max(size, 1);
        int safePage = Math.max(page, 1);
        int offset = (safePage - 1) * safeSize;
        int total = a2uiMapper.countTemplates(keyword, templateStatus, riskLevel, visibilityScope, resourceScope, category);
        List<Map<String, Object>> content = a2uiMapper.selectTemplates(keyword, templateStatus, riskLevel, visibilityScope, resourceScope, category, safeSize, offset);
        return PageResponse.of(content, total, safePage, safeSize);
    }

    public Map<String, Object> getById(Integer templateId) {
        Map<String, Object> template = a2uiMapper.selectTemplateById(templateId);
        if (template == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        Map<String, Object> currentVersion = a2uiMapper.selectCurrentVersion(templateId);
        template.put("currentVersion", currentVersion);
        return template;
    }

    @Transactional
    public Map<String, Object> create(String name, String desc, String surfaceId, String category,
                                       String tags, String scenarios, Integer riskLevel,
                                       String visibilityScopes, String iconConfig, Integer sortOrder,
                                       String resourceScope, String ownerAppAgentId, String ownerAvatarInstanceId) {
        Map<String, Object> existing = a2uiMapper.selectTemplateByName(name, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Template name already exists: " + name);
        }

        A2uiTemplateEntity entity = new A2uiTemplateEntity();
        entity.setTemplateName(name);
        entity.setTemplateDesc(desc);
        entity.setSurfaceId(surfaceId);
        entity.setCategory(category);
        entity.setTags(tags);
        entity.setScenarios(scenarios);
        entity.setRiskLevel(riskLevel);
        entity.setVisibilityScopes(visibilityScopes);
        entity.setIconConfig(iconConfig);
        entity.setSortOrder(sortOrder);
        entity.setResourceScope(resourceScope);
        entity.setTemplateStatus(DRAFT);
        entity.setActionCount(0);
        entity.setCallCount(0);
        entity.setOwnerUserId("local-user");
        entity.setOwnerAppAgentId(ownerAppAgentId);
        entity.setOwnerAvatarInstanceId(ownerAvatarInstanceId);
        entity.setCreatedBy("local-user");
        entity.setModifiedBy("local-user");

        a2uiMapper.insert(entity);
        return getById(entity.getTemplateId());
    }

    @Transactional
    public Map<String, Object> update(Integer templateId, Map<String, Object> mutations) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }

        if (mutations.containsKey("templateName")) {
            String newName = (String) mutations.get("templateName");
            Map<String, Object> nameCheck = a2uiMapper.selectTemplateByName(newName, templateId);
            if (nameCheck != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Template name already exists: " + newName);
            }
        }

        A2uiTemplateEntity entity = new A2uiTemplateEntity();
        entity.setTemplateId(templateId);
        if (mutations.containsKey("templateName")) entity.setTemplateName((String) mutations.get("templateName"));
        if (mutations.containsKey("templateDesc")) entity.setTemplateDesc((String) mutations.get("templateDesc"));
        if (mutations.containsKey("surfaceId")) entity.setSurfaceId((String) mutations.get("surfaceId"));
        if (mutations.containsKey("category")) entity.setCategory((String) mutations.get("category"));
        if (mutations.containsKey("tags")) entity.setTags((String) mutations.get("tags"));
        if (mutations.containsKey("scenarios")) entity.setScenarios((String) mutations.get("scenarios"));
        if (mutations.containsKey("riskLevel")) entity.setRiskLevel(toInteger(mutations.get("riskLevel")));
        if (mutations.containsKey("visibilityScopes")) entity.setVisibilityScopes((String) mutations.get("visibilityScopes"));
        if (mutations.containsKey("iconConfig")) entity.setIconConfig((String) mutations.get("iconConfig"));
        if (mutations.containsKey("sortOrder")) entity.setSortOrder(toInteger(mutations.get("sortOrder")));
        if (mutations.containsKey("operationRemark")) entity.setOperationRemark((String) mutations.get("operationRemark"));
        if (mutations.containsKey("resourceScope")) entity.setResourceScope((String) mutations.get("resourceScope"));
        entity.setModifiedBy("local-user");

        a2uiMapper.updateById(entity);
        return getById(templateId);
    }

    @Transactional
    public void delete(Integer templateId, boolean forceUnbind) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }

        int appAgentBindings = agentA2uiBindingMapper.countAppAgentBindings(templateId);
        int avatarBindings = avatarA2uiBindingMapper.countAvatarBindings(templateId);

        if ((appAgentBindings > 0 || avatarBindings > 0) && !forceUnbind) {
            throw new AppException(HttpStatus.BAD_REQUEST,
                    "Template has active bindings. Remove bindings first or set forceUnbind=true.");
        }

        if (forceUnbind) {
            agentA2uiBindingMapper.softDeleteAppAgentBindingsByTemplateId(templateId);
            avatarA2uiBindingMapper.softDeleteAvatarBindingsByTemplateId(templateId);
        }

        a2uiMapper.softDeleteTemplateVersions(templateId);
        a2uiMapper.softDeleteTemplate(templateId);
    }

    @Transactional
    public Map<String, Object> enable(Integer templateId) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        int currentStatus = toInteger(existing.get("templateStatus"));
        if (currentStatus != DRAFT) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only DRAFT templates can be enabled. Current status: " + currentStatus);
        }
        a2uiMapper.updateTemplateStatus(templateId, PUBLISHED);
        return getById(templateId);
    }

    @Transactional
    public Map<String, Object> disable(Integer templateId) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        int currentStatus = toInteger(existing.get("templateStatus"));
        if (currentStatus != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED templates can be disabled. Current status: " + currentStatus);
        }
        a2uiMapper.updateTemplateStatus(templateId, DISABLED);
        return getById(templateId);
    }

    // ---- Version management ----

    public List<Map<String, Object>> listVersions(Integer templateId) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        return a2uiMapper.selectVersions(templateId);
    }

    @Transactional
    public Map<String, Object> promoteVersion(Integer templateId, Integer versionId) {
        Map<String, Object> version = a2uiMapper.selectVersionById(versionId);
        if (version == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Version not found: " + versionId);
        }
        a2uiMapper.clearCurrentVersions(templateId);
        a2uiMapper.updateVersionIsCurrent(versionId, 1);

        String componentSummary = (String) version.get("componentSummary");
        String contextParams = (String) version.get("contextParams");
        String loadEvents = (String) version.get("loadEvents");
        String actionEvents = (String) version.get("actionEvents");
        a2uiMapper.promoteCurrentVersion(templateId, versionId, componentSummary, contextParams, loadEvents, actionEvents);

        return getById(templateId);
    }

    @Transactional
    public Map<String, Object> uploadVersion(Integer templateId, String versionNo, String fileName,
                                               String fileContent, String rawJson, String componentSummary,
                                               String contextParams, String loadEvents, String actionEvents,
                                               String versionNote) {
        Map<String, Object> existing = a2uiMapper.selectTemplateById(templateId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }

        A2uiTemplateVersionEntity versionEntity = new A2uiTemplateVersionEntity();
        versionEntity.setTemplateId(templateId);
        versionEntity.setVersionNo(versionNo);
        versionEntity.setFileName(fileName);
        versionEntity.setFileSize(fileContent != null ? fileContent.length() : 0);
        versionEntity.setFileHash(null);
        versionEntity.setStorageKey(null);
        versionEntity.setValidationStatus("pending");
        versionEntity.setRawJson(rawJson);
        versionEntity.setComponentSummary(componentSummary);
        versionEntity.setContextParams(contextParams);
        versionEntity.setLoadEvents(loadEvents);
        versionEntity.setActionEvents(actionEvents);
        versionEntity.setVersionNote(versionNote);
        versionEntity.setIsCurrent(1);
        versionEntity.setCreatedBy("local-user");

        a2uiVersionMapper.insert(versionEntity);

        // Clear old current flag, set new version as current, update template
        a2uiMapper.clearCurrentVersions(templateId);
        a2uiMapper.updateVersionIsCurrent(versionEntity.getVersionId(), 1);
        a2uiMapper.updateTemplateCurrentVersion(templateId, versionEntity.getVersionId());

        return a2uiMapper.selectVersionById(versionEntity.getVersionId());
    }

    public Map<String, Object> getVersionById(Integer versionId) {
        Map<String, Object> version = a2uiMapper.selectVersionById(versionId);
        if (version == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Version not found: " + versionId);
        }
        return version;
    }

    public Map<String, Object> downloadVersionJson(Integer versionId) {
        Map<String, Object> version = a2uiMapper.selectVersionById(versionId);
        if (version == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Version not found: " + versionId);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("versionId", version.get("versionId"));
        result.put("templateId", version.get("templateId"));
        result.put("versionNo", version.get("versionNo"));
        result.put("fileName", version.get("fileName"));
        result.put("rawJson", version.get("rawJson"));
        return result;
    }

    // ---- App-agent binding ----

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listAppAgentA2uiTemplates(String appAgentId) {
        return (List<Map<String, Object>>) (List<?>) agentA2uiBindingMapper.selectAppAgentA2uiTemplates(appAgentId);
    }

    @Transactional
    public Map<String, Object> bindAppAgent(String appAgentId, Integer templateId, String config) {
        Map<String, Object> template = a2uiMapper.selectTemplateById(templateId);
        if (template == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        int status = toInteger(template.get("templateStatus"));
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED templates can be bound. Status: " + status);
        }
        int existing = agentA2uiBindingMapper.countAppAgentA2uiBinding(appAgentId, templateId);
        if (existing > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Template already bound to this app-agent.");
        }

        AgentA2uiBindingEntity binding = new AgentA2uiBindingEntity();
        binding.setAppAgentId(appAgentId);
        binding.setTemplateId(templateId);
        binding.setBindStatus(1);
        binding.setConfig(config);
        binding.setCreatedBy("local-user");
        binding.setModifiedBy("local-user");

        agentA2uiBindingMapper.insert(binding);

        Map<String, Object> result = new HashMap<>();
        result.put("agentrtA2uiTemplateId", binding.getAgentrtA2uiTemplateId());
        result.put("appAgentId", appAgentId);
        result.put("templateId", templateId);
        result.put("bindStatus", 1);
        return result;
    }

    @Transactional
    public void unbindAppAgent(String appAgentId, Integer templateId) {
        int existing = agentA2uiBindingMapper.countAppAgentA2uiBinding(appAgentId, templateId);
        if (existing == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for app-agent/template.");
        }
        agentA2uiBindingMapper.softDeleteAppAgentBinding(appAgentId, templateId);
    }

    // ---- Avatar instance binding ----

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listAvatarInstanceA2uiTemplates(String avatarInstanceId) {
        return (List<Map<String, Object>>) (List<?>) avatarA2uiBindingMapper.selectAvatarInstanceA2uiTemplates(avatarInstanceId);
    }

    @Transactional
    public Map<String, Object> bindAvatarInstance(String avatarInstanceId, Integer templateId,
                                                    Integer versionId, String config) {
        Map<String, Object> template = a2uiMapper.selectTemplateById(templateId);
        if (template == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template not found: " + templateId);
        }
        int status = toInteger(template.get("templateStatus"));
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED templates can be bound. Status: " + status);
        }
        int existing = avatarA2uiBindingMapper.countAvatarA2uiBinding(avatarInstanceId, templateId);
        if (existing > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Template already bound to this avatar instance.");
        }

        AvatarA2uiBindingEntity binding = new AvatarA2uiBindingEntity();
        binding.setAvatarInstanceId(avatarInstanceId);
        binding.setTemplateId(templateId);
        binding.setVersionId(versionId);
        binding.setIsEnabled(1);
        binding.setConfig(config);
        binding.setBoundAt(null); // SQLite will handle via default or datetime
        binding.setCreatedBy("local-user");
        binding.setModifiedBy("local-user");

        avatarA2uiBindingMapper.insert(binding);

        Map<String, Object> result = new HashMap<>();
        result.put("avatarInstanceA2uiTemplateId", binding.getAvatarInstanceA2uiTemplateId());
        result.put("avatarInstanceId", avatarInstanceId);
        result.put("templateId", templateId);
        result.put("versionId", versionId);
        result.put("isEnabled", 1);
        return result;
    }

    @Transactional
    public void unbindAvatarInstance(String avatarInstanceId, Integer templateId) {
        int existing = avatarA2uiBindingMapper.countAvatarA2uiBinding(avatarInstanceId, templateId);
        if (existing == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for avatar instance/template.");
        }
        avatarA2uiBindingMapper.softDeleteAvatarBinding(avatarInstanceId, templateId);
    }

    @Transactional
    public void toggleAvatarBinding(String avatarInstanceId, Integer templateId, Integer isEnabled) {
        int existing = avatarA2uiBindingMapper.countAvatarA2uiBinding(avatarInstanceId, templateId);
        if (existing == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for avatar instance/template.");
        }
        avatarA2uiBindingMapper.updateAvatarBindingEnabled(avatarInstanceId, templateId, isEnabled);
    }

    // ---- Helper ----

    private Integer toInteger(Object value) {
        if (value == null) return null;
        if (value instanceof Integer) return (Integer) value;
        if (value instanceof Number) return ((Number) value).intValue();
        return Integer.parseInt(value.toString());
    }
}
