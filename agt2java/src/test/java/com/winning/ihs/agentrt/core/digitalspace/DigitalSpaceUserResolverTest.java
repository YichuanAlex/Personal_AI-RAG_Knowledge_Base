package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.mapper.UserMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DigitalSpaceUserResolverTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalMode;
    private String originalUrlTemplate;
    private MapperHolder originalMapperHolder;

    @BeforeEach
    void setUp() {
        originalMapperHolder = MapperHolder.INSTANCE;
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalMode = props.getDeployment().getMode();
        originalUrlTemplate = props.getDigitalSpace().getDoppel().getUrlTemplate();

        props.setRootDir(tempDir.toString());
        props.getDeployment().setMode("standalone");
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getDoppel().setLocal("doppel");
        props.getDigitalSpace().getDoppel().setBaseUrl("http://example.invalid/admin");
        props.getDigitalSpace().getDoppel().setUrlTemplate("{base}/doppel-{usercode}-repo.git");
    }

    @AfterEach
    void tearDown() {
        MapperHolder.INSTANCE = originalMapperHolder;
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setMode(originalMode);
        props.getDigitalSpace().getDoppel().setUrlTemplate(originalUrlTemplate);
    }

    @Test
    void resolveUserCodeFallsBackToUserIdWithoutDb() {
        assertThat(DigitalSpaceUserResolver.resolveUserCode("tester_user")).isEqualTo("tester_user");
    }

    @Test
    void resolveUserCodeMapsNumericUserIdViaDb() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.getUserCodeById("1776648119381707")).thenReturn("admin");
        MapperHolder holder = new MapperHolder();
        holder.userMapper = userMapper;
        MapperHolder.INSTANCE = holder;

        assertThat(DigitalSpaceUserResolver.resolveUserCode("1776648119381707")).isEqualTo("admin");
        assertThat(DigitalSpaceUserResolver.localDirKey("1776648119381707")).isEqualTo("admin");
    }

    @Test
    void localDirKeyIsBareUserCode() {
        assertThat(DigitalSpaceUserResolver.localDirKey("admin")).isEqualTo("admin");
        assertThat(DigitalSpaceUserResolver.userCodeFromRepoDirName("user-admin")).isEqualTo("admin");
    }

    @Test
    void doppelUserRepoPathUsesBareUserCode() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path path = DigitalSpacePathResolver.doppelUserRepo(props, "admin");
        assertThat(path).isEqualTo(
                tempDir.resolve("dspace/doppel/admin").toAbsolutePath().normalize());
    }

    @Test
    void resolveUrlUsesDoppelTemplate() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String url = props.getDigitalSpace().getDoppel().resolveUrl("admin");
        assertThat(url).isEqualTo("http://example.invalid/admin/doppel-admin-repo.git");
    }
}
