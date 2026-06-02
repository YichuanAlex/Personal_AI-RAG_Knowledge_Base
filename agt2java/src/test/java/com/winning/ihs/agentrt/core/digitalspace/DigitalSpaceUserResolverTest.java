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
        originalUrlTemplate = props.getDigitalSpace().getUsers().getUrlTemplate();

        props.setRootDir(tempDir.toString());
        props.getDeployment().setMode("standalone");
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDigitalSpace().getUsers().setBaseUrl("http://example.invalid/admin");
        props.getDigitalSpace().getUsers().setUrlTemplate("{base}/user-{usercode}-repo.git");
    }

    @AfterEach
    void tearDown() {
        MapperHolder.INSTANCE = originalMapperHolder;
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setMode(originalMode);
        props.getDigitalSpace().getUsers().setUrlTemplate(originalUrlTemplate);
    }

    @Test
    void resolveUserCodeFallsBackToUserIdWithoutDb() {
        assertThat(DigitalSpaceUserResolver.resolveUserCode("tester_user")).isEqualTo("tester_user");
    }

    @Test
    void resolveUserCodeMapsNumericUserIdViaDb() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.getUserCodeById("1776648119381707")).thenReturn("tester_user");
        MapperHolder holder = new MapperHolder();
        holder.userMapper = userMapper;
        MapperHolder.INSTANCE = holder;

        assertThat(DigitalSpaceUserResolver.resolveUserCode("1776648119381707")).isEqualTo("tester_user");
        assertThat(DigitalSpaceUserResolver.localDirKey("1776648119381707")).isEqualTo("user-tester_user");
    }

    @Test
    void localDirKeyUsesUserPrefix() {
        assertThat(DigitalSpaceUserResolver.localDirKey("tester_user")).isEqualTo("user-tester_user");
        assertThat(DigitalSpaceUserResolver.userRepoDirName("tester_user")).isEqualTo("user-tester_user");
        assertThat(DigitalSpaceUserResolver.userCodeFromRepoDirName("user-tester_user")).isEqualTo("tester_user");
    }

    @Test
    void userRepoPathUsesUserPrefixSegment() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path path = DigitalSpacePathResolver.userRepo(props, "tester_user");
        assertThat(path).isEqualTo(
                tempDir.resolve("dspace/users/user-tester_user").toAbsolutePath().normalize());
    }

    @Test
    void userRepoPathFallsBackToLegacyUserIdDir() throws Exception {
        Path usersRoot = tempDir.resolve("dspace/users");
        java.nio.file.Files.createDirectories(usersRoot.resolve("1776648119381707"));
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path path = DigitalSpacePathResolver.userRepo(props, "1776648119381707");
        assertThat(path).isEqualTo(
                usersRoot.resolve("1776648119381707").toAbsolutePath().normalize());
    }

    @Test
    void resolveUrlUsesUserCodeInTemplate() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String url = props.getDigitalSpace().getUsers().resolveUrl("tester_user");
        assertThat(url).isEqualTo("http://example.invalid/admin/user-tester_user-repo.git");
    }
}
