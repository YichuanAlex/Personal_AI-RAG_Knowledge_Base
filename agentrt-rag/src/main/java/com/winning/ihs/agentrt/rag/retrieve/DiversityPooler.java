package com.winning.ihs.agentrt.rag.retrieve;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;

public class DiversityPooler {

    public List<KnowledgePassage> pool(List<KnowledgePassage> candidates, DiversityOptions opts) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        Map<String, Integer> groupCounts = new HashMap<>();
        List<KnowledgePassage> keepers = new ArrayList<>();
        List<KnowledgePassage> overflow = new ArrayList<>();
        for (KnowledgePassage p : candidates) {
            String key = groupKey(p);
            int count = groupCounts.merge(key, 1, Integer::sum);
            if (count <= opts.maxPerGroup()) {
                keepers.add(p);
            } else {
                overflow.add(p);
            }
        }
        if (overflow.isEmpty() || opts.hardCap()) return keepers;
        keepers.addAll(overflow);
        return keepers;
    }

    static String groupKey(KnowledgePassage p) {
        Map<String, String> meta = p.metadata();
        if (meta != null) {
            String parentId = meta.get("parentChunkId");
            if (parentId != null && !parentId.isEmpty()) return "parent:" + parentId;
            String pageNo = meta.get("pageNo");
            if (pageNo != null && !pageNo.isEmpty()) return "page:" + p.docId() + ":" + pageNo;
        }
        return "doc:" + p.docId();
    }
}