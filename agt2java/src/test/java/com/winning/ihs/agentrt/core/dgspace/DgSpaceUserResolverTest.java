package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.StoreConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DgSpaceUserResolverTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private StoreConfig.Mode originalStoreMode;
    private String originalUrlTemplate;
    private MapperHolder originalMapperHolder;

    @BeforeEach
    void setUp() {
        originalMapperHolder = MapperHolder.INSTANCE;
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalStoreMode = props.getStore().getMode();
        originalUrlTemplate = props.getDgSpace().getDoppel().getUrlTemplate();

        props.setRootDir(tempDir.toString());
        props.getStore().setMode("disk");
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getDoppel().setBaseUrl("http://example.invalid/admin");
        props.getDgSpace().getDoppel().setUrlTemplate("{base}/doppel-{usercode}-repo.git");
    }

    @AfterEach
    void tearDown() {
        MapperHolder.INSTANCE = originalMapperHolder;
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getStore().setMode(originalStoreMode == StoreConfig.Mode.DB ? "db" : "disk");
        props.getDgSpace().getDoppel().setUrlTemplate(originalUrlTemplate);
    }

    @Test
    void resolveUserCodeFallsBackToUserIdWithoutDb() {
        assertThat(DgSpaceUserResolver.resolveUserCode("tester_user")).isEqualTo("tester_user");
    }

    @Test
    void resolveUserCodeMapsNumericUserIdViaDb() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.getUserCodeById("1776648119381707")).thenReturn("admin");
        MapperHolder holder = new MapperHolder();
        holder.userMapper = userMapper;
        MapperHolder.INSTANCE = holder;

        assertThat(DgSpaceUserResolver.resolveUserCode("1776648119381707")).isEqualTo("admin");
        assertThat(DgSpaceUserResolver.localDirKey("1776648119381707")).isEqualTo("admin");
    }

    @Test
    void localDirKeyIsBareUserCode() {
        assertThat(DgSpaceUserResolver.localDirKey("admin")).isEqualTo("admin");
        assertThat(DgSpaceUserResolver.userCodeFromRepoDirName("user-admin")).isEqualTo("admin");
    }

    @Test
    void doppelUserRepoPathUsesBareUserCode() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path path = DgSpacePathResolver.doppelUserRepo(props, "admin");
        assertThat(path).isEqualTo(
                tempDir.resolve("dspace/doppel/admin").toAbsolutePath().normalize());
    }

    @Test
    void resolveUrlUsesDoppelTemplate() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String url = props.getDgSpace().getDoppel().resolveUrl("admin");
        assertThat(url).isEqualTo("http://example.invalid/admin/doppel-admin-repo.git");
    }
}
