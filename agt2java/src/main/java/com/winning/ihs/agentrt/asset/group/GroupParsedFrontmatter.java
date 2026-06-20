package com.winning.ihs.agentrt.asset.group;

import java.util.Map;

/** group.md YAML frontmatter 解析结果。 */
public class GroupParsedFrontmatter {

    private final Map<String, Object> data;
    private final String markdownBody;

    public GroupParsedFrontmatter(Map<String, Object> data, String markdownBody) {
        this.data = data;
        this.markdownBody = markdownBody;
    }

    public Map<String, Object> data() { return data; }

    public String markdownBody() { return markdownBody; }
}
