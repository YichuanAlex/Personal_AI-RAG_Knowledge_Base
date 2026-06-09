package com.winning.ihs.agentrt.rest.sync;

import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RestSwaggerCatalogSyncYamlTest {

    @Test
    void isExcludedGroupSkipsFrameworkSwaggerGroups() {
        assertThat(RestSwaggerCatalogSync.isExcludedGroup("ccp.server")).isTrue();
        assertThat(RestSwaggerCatalogSync.isExcludedGroup("winex.appfw")).isTrue();
        assertThat(RestSwaggerCatalogSync.isExcludedGroup("default")).isFalse();
        assertThat(RestSwaggerCatalogSync.isExcludedGroup("winning-his-infusion")).isFalse();
    }

    @Test
    void dumpYamlHandlesJsonTextNodeValues() throws Exception {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("note", TextNode.valueOf("hello"));
        meta.put("tags", List.of(TextNode.valueOf("框架-查询服务")));

        assertThatCode(() -> RestSwaggerCatalogSync.dumpYaml(meta)).doesNotThrowAnyException();
        String yaml = RestSwaggerCatalogSync.dumpYaml(meta);
        assertThat(yaml).contains("note: \"hello\"");
        assertThat(yaml).contains("- \"框架-查询服务\"");
    }
}
