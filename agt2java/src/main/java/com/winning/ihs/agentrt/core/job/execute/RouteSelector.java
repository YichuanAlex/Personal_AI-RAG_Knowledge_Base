package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobInstance;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.zip.CRC32;

@Component
public class RouteSelector {

    private final JobProperties properties;

    public RouteSelector(JobProperties properties) {
        this.properties = properties;
    }

    public boolean canClaim(JobDef def, List<JobInstance> online) {
        if (online == null || online.isEmpty()) {
            return true;
        }
        String strategy = def.getRouteStrategy() != null ? def.getRouteStrategy() : "any";
        String self = properties.getInstanceId();
        return switch (strategy) {
            case "any" -> true;
            case "hash_workspace" -> hashSlot(def.getScope(), online) == indexOf(self, online);
            case "least_busy" -> pickLeastBusy(online).getInstanceId().equals(self);
            case "pin_instance" -> self.equals(def.getParamsJson());
            default -> true;
        };
    }

    private int hashSlot(String scope, List<JobInstance> online) {
        CRC32 crc = new CRC32();
        crc.update((scope != null ? scope : "").getBytes(StandardCharsets.UTF_8));
        return (int) (crc.getValue() % online.size());
    }

    private int indexOf(String instanceId, List<JobInstance> online) {
        List<JobInstance> sorted = online.stream()
                .sorted(Comparator.comparing(JobInstance::getInstanceId))
                .toList();
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getInstanceId().equals(instanceId)) {
                return i;
            }
        }
        return -1;
    }

    /** 供路由测试与调度诊断使用。 */
    public JobInstance selectLeastBusy(List<JobInstance> online) {
        return pickLeastBusy(online);
    }

    private JobInstance pickLeastBusy(List<JobInstance> online) {
        return online.stream()
                .min(Comparator.comparingInt(JobInstance::getActiveJobs)
                        .thenComparing(JobInstance::getInstanceId))
                .orElse(online.get(0));
    }
}
