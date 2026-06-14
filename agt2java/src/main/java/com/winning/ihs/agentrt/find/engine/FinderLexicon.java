package com.winning.ihs.agentrt.find.engine;

/**
 * finder/ 目录下生产检索 L2 同义词资源（main/resources/finder/*.yaml）。
 */
public enum FinderLexicon {

    REST("finder/rest.yaml"),
    MCP("finder/mcp.yaml"),
    TOOL("finder/tool.yaml"),
    SKILL("finder/skill.yaml");

    private final String classpath;

    FinderLexicon(String classpath) {
        this.classpath = classpath;
    }

    public String classpath() {
        return classpath;
    }

    public L2SynonymDictionary load() {
        return L2SynonymDictionary.loadClasspath(classpath);
    }

    public L2QueryExpander expander() {
        return new L2QueryExpander(load());
    }
}
