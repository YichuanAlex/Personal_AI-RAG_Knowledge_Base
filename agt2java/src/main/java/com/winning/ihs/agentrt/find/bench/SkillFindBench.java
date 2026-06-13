package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.core.skills.SkillFindSearch;
import com.winning.ihs.agentrt.core.skills.SkillGoldenBridge;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillLegacySearch;
import com.winning.ihs.agentrt.core.skills.SkillSearchDocumentAdapter;
import com.winning.ihs.agentrt.core.skills.SkillSearchUtil;
import com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.model.EvalDataset;
import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;
import com.winning.ihs.agentrt.find.bench.report.ToolFindEvalReporter;
import com.winning.ihs.agentrt.find.bench.runner.EvalRunner;
import com.winning.ihs.agentrt.find.bench.runner.SearchStrategy;
import com.winning.ihs.agentrt.find.model.SearchResult;

import java.util.List;

/** Skill 生产接入评测 — Legacy vs P-OPT */
public final class SkillFindBench {

    private SkillFindBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        List<SkillInfo> skills = SkillGoldenBridge.toSkillInfos(dataset.corpus());
        EvalRunner runner = new EvalRunner();
        SkillFindSearch findSearch = SkillFindSearch.build(skills, null, null);
        return runner.compare(List.of(
                legacyStrategy(skills),
                productionStrategy(findSearch)
        ), dataset);
    }

    public static EvalMetrics runProductionOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        List<SkillInfo> skills = SkillGoldenBridge.toSkillInfos(dataset.corpus());
        SkillFindSearch findSearch = SkillFindSearch.build(skills, null, null);
        return new EvalRunner().evaluate(productionStrategy(findSearch), dataset);
    }

    public static String runAndReport(String resourcePath) {
        return new ToolFindEvalReporter("Skill").toMarkdown(runClasspath(resourcePath));
    }

    private static SearchStrategy legacyStrategy(List<SkillInfo> skills) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "Skill-Legacy";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                SkillSearchUtil.SearchResult result =
                        SkillLegacySearch.execute(skills, query, null, null, topK);
                return result.getSkills().stream()
                        .map(skill -> new SearchResult(
                                SkillSearchDocumentAdapter.toDocument(skill),
                                result.getScores().getOrDefault(skill.getName(), 0.0)))
                        .toList();
            }
        };
    }

    private static SearchStrategy productionStrategy(SkillFindSearch findSearch) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "Skill-P-OPT";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                SkillSearchUtil.SearchResult result = findSearch.search(query, topK);
                return result.getSkills().stream()
                        .map(skill -> new SearchResult(
                                SkillSearchDocumentAdapter.toDocument(skill),
                                result.getScores().getOrDefault(skill.getName(), 0.0)))
                        .toList();
            }
        };
    }
}
