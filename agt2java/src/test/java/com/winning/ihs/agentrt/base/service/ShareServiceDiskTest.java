package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ShareServiceDiskTest {

    @TempDir
    Path tempDir;

    private AutoCloseable isolated;
    private MapperHolder originalMapperHolder;

    @BeforeEach
    void setUp() throws Exception {
        originalMapperHolder = MapperHolder.INSTANCE;
        MapperHolder.INSTANCE = null;
        isolated = StorageTestSupport.isolate(tempDir);
        new ShareService();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        MapperHolder.INSTANCE = originalMapperHolder;
    }

    @Test
    void createSharePersistsToDiskWhenMapperUnavailable() {
        Share share = ShareService.INSTANCE.create("ses_test", "user_1", "msg_1", true);

        assertThat(share.getShareCode()).hasSize(6);
        assertThat(ShareService.INSTANCE.getShare(share.getId())).isNotNull();
        assertThat(ShareService.INSTANCE.getByShareCode(share.getShareCode()).getId()).isEqualTo(share.getId());
        assertThat(ShareService.INSTANCE.listBySession("ses_test")).hasSize(1);
    }
}
