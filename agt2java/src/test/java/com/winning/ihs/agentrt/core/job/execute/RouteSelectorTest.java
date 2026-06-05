package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobInstance;
import com.winning.ihs.agentrt.core.job.config.JobProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RouteSelectorTest {

    @Test
    void anyAllowsAllOnlineInstances() {
        JobProperties props = new JobProperties();
        RouteSelector selector = new RouteSelector(props);
        JobDef def = defWithRoute("any");
        List<JobInstance> online = List.of(inst("a", 1), inst("b", 2), inst("c", 3));
        props.setInstanceId("a");
        assertThat(selector.canClaim(def, online)).isTrue();
        props.setInstanceId("b");
        assertThat(selector.canClaim(def, online)).isTrue();
        props.setInstanceId("c");
        assertThat(selector.canClaim(def, online)).isTrue();
    }

    @Test
    void hashWorkspaceOnlyOneSlot() {
        JobDef def = defWithRoute("hash_workspace");
        def.setScope("workspace:mdt-agt");
        List<JobInstance> online = List.of(inst("inst-a", 0), inst("inst-b", 0));
        int allowed = 0;
        for (JobInstance in : online) {
            JobProperties props = new JobProperties();
            props.setInstanceId(in.getInstanceId());
            if (new RouteSelector(props).canClaim(def, online)) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(1);
    }

    @Test
    void leastBusyPicksMinActiveJobs() {
        JobDef def = defWithRoute("least_busy");
        List<JobInstance> online = List.of(inst("A", 3), inst("B", 1), inst("C", 2));
        RouteSelector selector = new RouteSelector(new JobProperties());
        assertThat(selector.selectLeastBusy(online).getInstanceId()).isEqualTo("B");
        JobProperties self = new JobProperties();
        self.setInstanceId("B");
        assertThat(new RouteSelector(self).canClaim(def, online)).isTrue();
        self.setInstanceId("A");
        assertThat(new RouteSelector(self).canClaim(def, online)).isFalse();
    }

    private static JobDef defWithRoute(String strategy) {
        JobDef def = new JobDef();
        def.setRouteStrategy(strategy);
        def.setScope("workspace:test");
        return def;
    }

    private static JobInstance inst(String id, int activeJobs) {
        JobInstance i = new JobInstance();
        i.setInstanceId(id);
        i.setActiveJobs(activeJobs);
        i.setStatus("ONLINE");
        return i;
    }
}
