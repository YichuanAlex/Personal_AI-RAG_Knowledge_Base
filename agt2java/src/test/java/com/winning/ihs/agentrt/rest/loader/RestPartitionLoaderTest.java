package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("REST集成测试，依赖dgspace环境")
class RestPartitionLoaderTest {

    @Test
    void loadFileParsesEndpointAndServices() throws Exception {
        Path path = Path.of("src/test/resources/rest-fixtures/test-partition-pbc.yaml");
        var partition = RestPartitionLoader.loadFile(path);
        assertThat(partition).isNotNull();
        assertThat(partition.code()).isEqualTo("test-partition-pbc");
        assertThat(partition.summary()).contains("Test partition");
        assertThat(partition.hasEndpoint()).isTrue();
        assertThat(partition.endpoint().baseUrl()).isEqualTo("http://127.0.0.1:9430");
        assertThat(partition.consulServices()).containsExactly("test-service-a", "test-service-b");
    }
}
