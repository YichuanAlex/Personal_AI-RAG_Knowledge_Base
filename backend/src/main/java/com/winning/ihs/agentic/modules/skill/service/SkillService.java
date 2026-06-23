package com.winning.ihs.agentic.modules.skill.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.winning.ihs.agentic.common.exception.AppException;
import com.winning.ihs.agentic.common.response.PageResponse;
import com.winning.ihs.agentic.modules.skill.entity.AgentSkillBindingEntity;
import com.winning.ihs.agentic.modules.skill.entity.AvatarSkillBindingEntity;
import com.winning.ihs.agentic.modules.skill.entity.SkillEntity;
import com.winning.ihs.agentic.modules.skill.mapper.AgentSkillBindingMapper;
import com.winning.ihs.agentic.modules.skill.mapper.AvatarSkillBindingMapper;
import com.winning.ihs.agentic.modules.skill.mapper.SkillMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service("agenticSkillService")
@RequiredArgsConstructor
public class SkillService {

    public static final int DRAFT = 0;
    public static final int PUBLISHED = 1;
    public static final int DISABLED = 3;

    private static final String DEFAULT_USER = "local-user";

    private final SkillMapper skillMapper;
    private final AgentSkillBindingMapper agentSkillBindingMapper;
    private final AvatarSkillBindingMapper avatarSkillBindingMapper;

    public PageResponse<Map<String, Object>> list(String keyword, Integer status, String scope,
                                                   String currentUserId, int page, int size) {
        int total = skillMapper.countSkills(keyword, status, scope, currentUserId);
        int offset = (page - 1) * size;
        List<Map<String, Object>> content = skillMapper.selectSkills(keyword, status, scope, currentUserId, size, offset);
        return PageResponse.of(content, total, page, size);
    }

    public Map<String, Object> getById(Long skillId) {
        Map<String, Object> skill = skillMapper.selectSkillById(skillId);
        if (skill == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }
        return skill;
    }

    public Map<String, Object> create(String name, String code, String desc, Integer type,
                                       String triggerMode, String config, String resourceScope,
                                       Long ownerAppAgentId, Long ownerAvatarInstanceId) {
        Map<String, Object> existing = skillMapper.selectSkillByCode(code, null);
        if (existing != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Skill code already exists: " + code);
        }

        SkillEntity entity = new SkillEntity();
        entity.setSkillName(name);
        entity.setSkillCode(code);
        entity.setSkillDesc(desc);
        entity.setSkillType(type);
        entity.setSkillStatus(DRAFT);
        entity.setTriggerMode(triggerMode);
        entity.setConfig(config);
        entity.setResourceScope(resourceScope);
        entity.setOwnerUserId(DEFAULT_USER);
        entity.setOwnerAppAgentId(ownerAppAgentId);
        entity.setOwnerAvatarInstanceId(ownerAvatarInstanceId);
        entity.setCallCount(0);

        skillMapper.insertSkill(entity);
        return skillMapper.selectSkillById(entity.getSkillId());
    }

    public Map<String, Object> update(Long skillId, Map<String, Object> mutation) {
        Map<String, Object> existing = skillMapper.selectSkillById(skillId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }

        if (mutation.containsKey("skillCode")) {
            String newCode = (String) mutation.get("skillCode");
            Map<String, Object> duplicate = skillMapper.selectSkillByCode(newCode, skillId);
            if (duplicate != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Skill code already exists: " + newCode);
            }
        }

        SkillEntity entity = new SkillEntity();
        entity.setSkillId(skillId);

        if (mutation.containsKey("skillName")) entity.setSkillName((String) mutation.get("skillName"));
        else entity.setSkillName((String) existing.get("skill_name"));
        if (mutation.containsKey("skillCode")) entity.setSkillCode((String) mutation.get("skillCode"));
        else entity.setSkillCode((String) existing.get("skill_code"));
        if (mutation.containsKey("skillDesc")) entity.setSkillDesc((String) mutation.get("skillDesc"));
        else entity.setSkillDesc((String) existing.get("skill_desc"));
        if (mutation.containsKey("skillType")) entity.setSkillType((Integer) mutation.get("skillType"));
        else entity.setSkillType(((Number) existing.get("skill_type")).intValue());
        if (mutation.containsKey("triggerMode")) entity.setTriggerMode((String) mutation.get("triggerMode"));
        else entity.setTriggerMode((String) existing.get("trigger_mode"));
        if (mutation.containsKey("config")) entity.setConfig((String) mutation.get("config"));
        else entity.setConfig((String) existing.get("config"));
        if (mutation.containsKey("resourceScope")) entity.setResourceScope((String) mutation.get("resourceScope"));
        else entity.setResourceScope((String) existing.get("resource_scope"));
        if (mutation.containsKey("ownerUserId")) entity.setOwnerUserId((String) mutation.get("ownerUserId"));
        else entity.setOwnerUserId((String) existing.get("owner_user_id"));
        if (mutation.containsKey("ownerAppAgentId")) entity.setOwnerAppAgentId(((Number) mutation.get("ownerAppAgentId")).longValue());
        else entity.setOwnerAppAgentId(existing.get("owner_app_agent_id") != null ? ((Number) existing.get("owner_app_agent_id")).longValue() : null);
        if (mutation.containsKey("ownerAvatarInstanceId")) entity.setOwnerAvatarInstanceId(((Number) mutation.get("ownerAvatarInstanceId")).longValue());
        else entity.setOwnerAvatarInstanceId(existing.get("owner_avatar_instance_id") != null ? ((Number) existing.get("owner_avatar_instance_id")).longValue() : null);

        skillMapper.updateSkill(entity);
        return skillMapper.selectSkillById(skillId);
    }

    public void delete(Long skillId, boolean forceUnbind) {
        Map<String, Object> existing = skillMapper.selectSkillById(skillId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }

        QueryWrapper<AgentSkillBindingEntity> agentCountWrapper = new QueryWrapper<>();
        agentCountWrapper.eq("skill_id", skillId);
        int agentBindings = agentSkillBindingMapper.selectCount(agentCountWrapper).intValue();

        QueryWrapper<AvatarSkillBindingEntity> avatarCountWrapper = new QueryWrapper<>();
        avatarCountWrapper.eq("skill_id", skillId);
        int avatarBindings = avatarSkillBindingMapper.selectCount(avatarCountWrapper).intValue();

        if ((agentBindings > 0 || avatarBindings > 0) && !forceUnbind) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Skill has active bindings");
        }

        if (forceUnbind) {
            QueryWrapper<AgentSkillBindingEntity> agentDeleteWrapper = new QueryWrapper<>();
            agentDeleteWrapper.eq("skill_id", skillId);
            agentSkillBindingMapper.delete(agentDeleteWrapper);

            QueryWrapper<AvatarSkillBindingEntity> avatarDeleteWrapper = new QueryWrapper<>();
            avatarDeleteWrapper.eq("skill_id", skillId);
            avatarSkillBindingMapper.delete(avatarDeleteWrapper);
        }

        skillMapper.softDeleteSkill(skillId);
    }

    public void publish(Long skillId) {
        Map<String, Object> existing = skillMapper.selectSkillById(skillId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }
        int currentStatus = ((Number) existing.get("skill_status")).intValue();
        if (currentStatus != DRAFT) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only DRAFT skills can be published");
        }
        skillMapper.updateSkillStatus(skillId, PUBLISHED);
    }

    public void disable(Long skillId) {
        Map<String, Object> existing = skillMapper.selectSkillById(skillId);
        if (existing == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }
        int currentStatus = ((Number) existing.get("skill_status")).intValue();
        if (currentStatus != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED skills can be disabled");
        }
        skillMapper.updateSkillStatus(skillId, DISABLED);
    }

    // ===== App-Agent binding (uses AgentSkillBindingMapper) =====

    public List<Map<String, Object>> listAppAgentSkills(Long appAgentId) {
        return skillMapper.selectAppAgentSkills(appAgentId);
    }

    public void bindAppAgent(Long appAgentId, Long skillId, String config) {
        Map<String, Object> skill = skillMapper.selectSkillById(skillId);
        if (skill == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }
        int status = ((Number) skill.get("skill_status")).intValue();
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED skills can be bound");
        }

        QueryWrapper<AgentSkillBindingEntity> countWrapper = new QueryWrapper<>();
        countWrapper.eq("app_agent_id", appAgentId).eq("skill_id", skillId);
        int count = agentSkillBindingMapper.selectCount(countWrapper).intValue();
        if (count > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Skill already bound to this agent");
        }

        AgentSkillBindingEntity binding = new AgentSkillBindingEntity();
        binding.setAppAgentId(appAgentId);
        binding.setSkillId(skillId);
        binding.setConfig(config);
        binding.setCreatedBy(DEFAULT_USER);
        binding.setModifiedBy(DEFAULT_USER);

        agentSkillBindingMapper.insert(binding);
    }

    public void unbindAppAgent(Long appAgentId, Long skillId) {
        QueryWrapper<AgentSkillBindingEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("app_agent_id", appAgentId).eq("skill_id", skillId);
        int rows = agentSkillBindingMapper.delete(wrapper);
        if (rows == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for app-agent: " + appAgentId + ", skill: " + skillId);
        }
    }

    // ===== Avatar-instance binding (uses AvatarSkillBindingMapper) =====

    public List<Map<String, Object>> listAvatarInstanceSkills(Long avatarInstanceId) {
        return skillMapper.selectAvatarInstanceSkills(avatarInstanceId);
    }

    public void bindAvatarInstance(Long avatarInstanceId, Long skillId, String config) {
        Map<String, Object> skill = skillMapper.selectSkillById(skillId);
        if (skill == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Skill not found");
        }
        int status = ((Number) skill.get("skill_status")).intValue();
        if (status != PUBLISHED) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Only PUBLISHED skills can be bound");
        }

        QueryWrapper<AvatarSkillBindingEntity> countWrapper = new QueryWrapper<>();
        countWrapper.eq("avatar_instance_id", avatarInstanceId).eq("skill_id", skillId);
        int count = avatarSkillBindingMapper.selectCount(countWrapper).intValue();
        if (count > 0) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Skill already bound to this avatar instance");
        }

        AvatarSkillBindingEntity binding = new AvatarSkillBindingEntity();
        binding.setAvatarInstanceId(avatarInstanceId);
        binding.setSkillId(skillId);
        binding.setIsEnabled(1);
        binding.setConfig(config);
        binding.setCreatedBy(DEFAULT_USER);
        binding.setModifiedBy(DEFAULT_USER);

        avatarSkillBindingMapper.insert(binding);
    }

    public void unbindAvatarInstance(Long avatarInstanceId, Long skillId) {
        QueryWrapper<AvatarSkillBindingEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("avatar_instance_id", avatarInstanceId).eq("skill_id", skillId);
        int rows = avatarSkillBindingMapper.delete(wrapper);
        if (rows == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for avatar-instance: " + avatarInstanceId + ", skill: " + skillId);
        }
    }

    public void toggleAvatarBinding(Long avatarInstanceId, Long skillId, Integer isEnabled) {
        QueryWrapper<AvatarSkillBindingEntity> checkWrapper = new QueryWrapper<>();
        checkWrapper.eq("avatar_instance_id", avatarInstanceId).eq("skill_id", skillId);
        Long count = avatarSkillBindingMapper.selectCount(checkWrapper);
        if (count == 0) {
            throw new AppException(HttpStatus.NOT_FOUND, "Binding not found for avatar-instance: " + avatarInstanceId + ", skill: " + skillId);
        }

        UpdateWrapper<AvatarSkillBindingEntity> updateWrapper = new UpdateWrapper<>();
        updateWrapper.eq("avatar_instance_id", avatarInstanceId).eq("skill_id", skillId).set("is_enabled", isEnabled);
        avatarSkillBindingMapper.update(null, updateWrapper);
    }
}
