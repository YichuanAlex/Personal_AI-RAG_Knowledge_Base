package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 内存 schema 索引：datasource → domain → table → 元数据 */
public final class SchemaIndex {

    private static final Logger log = LoggerFactory.getLogger(SchemaIndex.class);

    public record TableEntry(String tableName, String description, String domain, String datasource, Path mdPath) {}

    public record SearchHit(TableEntry entry, int score) {}

    private final Map<String, Map<String, Map<String, TableEntry>>> byDatasource = new LinkedHashMap<>();
    private final List<TableEntry> allEntries = new ArrayList<>();

    private SchemaIndex() {}

    public static SchemaIndex build(DbScopeResult scope) {
        SchemaIndex index = new SchemaIndex();
        if (scope == null || !scope.hasAny()) {
            return index;
        }
        for (String dsName : scope.datasources().keySet()) {
            Map<String, Path> domains = SchemaPathResolver.resolveDomainFiles(scope, dsName);
            Map<String, Map<String, TableEntry>> domainMap = new LinkedHashMap<>();
            for (Map.Entry<String, Path> domainEntry : domains.entrySet()) {
                String domain = domainEntry.getKey();
                Path mdPath = domainEntry.getValue();
                Map<String, TableEntry> tables = new LinkedHashMap<>();
                for (SchemaMdParser.TableHeader header : SchemaMdParser.parseTableHeaders(mdPath)) {
                    TableEntry te = new TableEntry(header.tableName(), header.description(), domain, dsName, mdPath);
                    tables.put(header.tableName(), te);
                    index.allEntries.add(te);
                }
                domainMap.put(domain, Map.copyOf(tables));
            }
            if (!domainMap.isEmpty()) {
                index.byDatasource.put(dsName, Map.copyOf(domainMap));
            }
        }
        log.info("SchemaIndex built scope={} datasources={} tables={}",
                scope.scopeKey(), index.byDatasource.keySet(), index.allEntries.size());
        return index;
    }

    public boolean hasAny() {
        return !allEntries.isEmpty();
    }

    public int domainCount(String datasource) {
        Map<String, Map<String, TableEntry>> domains = byDatasource.get(datasource);
        return domains != null ? domains.size() : 0;
    }

    public int tableCount(String datasource) {
        Map<String, Map<String, TableEntry>> domains = byDatasource.get(datasource);
        if (domains == null) {
            return 0;
        }
        return domains.values().stream().mapToInt(Map::size).sum();
    }

    public List<String> listDomains(String datasource) {
        Map<String, Map<String, TableEntry>> domains = byDatasource.get(datasource);
        if (domains == null) {
            return List.of();
        }
        return new ArrayList<>(domains.keySet());
    }

    public List<TableEntry> listTables(String datasource, String domain) {
        Map<String, Map<String, TableEntry>> domains = byDatasource.get(datasource);
        if (domains == null) {
            return List.of();
        }
        Map<String, TableEntry> tables = domains.get(domain);
        if (tables == null) {
            return List.of();
        }
        return new ArrayList<>(tables.values());
    }

    public List<SearchHit> search(String datasource, String query, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<String> tokens = tokenize(q);
        List<SearchHit> hits = new ArrayList<>();
        for (TableEntry entry : allEntries) {
            if (datasource != null && !datasource.isBlank() && !datasource.equals(entry.datasource())) {
                continue;
            }
            int score = scoreEntry(entry, q, tokens);
            if (score > 0) {
                hits.add(new SearchHit(entry, score));
            }
        }
        hits.sort(Comparator.comparingInt(SearchHit::score).reversed()
                .thenComparing(h -> h.entry().tableName()));
        if (hits.size() > topK) {
            return hits.subList(0, topK);
        }
        return hits;
    }

    public TableEntry findTable(String datasource, String tableName) {
        if (tableName == null || tableName.isBlank()) {
            return null;
        }
        String target = tableName.trim().toUpperCase(Locale.ROOT);
        Map<String, Map<String, TableEntry>> domains = byDatasource.get(datasource);
        if (domains == null) {
            return null;
        }
        List<TableEntry> matches = new ArrayList<>();
        for (Map<String, TableEntry> tables : domains.values()) {
            TableEntry te = tables.get(target);
            if (te != null) {
                matches.add(te);
            }
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    public TableEntry findTableAnyDatasource(String tableName) {
        if (tableName == null || tableName.isBlank()) {
            return null;
        }
        String target = tableName.trim().toUpperCase(Locale.ROOT);
        List<TableEntry> matches = new ArrayList<>();
        for (TableEntry entry : allEntries) {
            if (target.equals(entry.tableName())) {
                matches.add(entry);
            }
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    public String findOtherDatasourceForTable(String currentDatasource, String tableName) {
        if (tableName == null || tableName.isBlank()) {
            return null;
        }
        String target = tableName.trim().toUpperCase(Locale.ROOT);
        String other = null;
        for (TableEntry entry : allEntries) {
            if (!target.equals(entry.tableName())) {
                continue;
            }
            if (currentDatasource != null && currentDatasource.equals(entry.datasource())) {
                continue;
            }
            if (other != null && !other.equals(entry.datasource())) {
                return null;
            }
            other = entry.datasource();
        }
        return other;
    }

    private static int scoreEntry(TableEntry entry, String fullQuery, List<String> tokens) {
        int score = 0;
        String table = entry.tableName().toLowerCase(Locale.ROOT);
        String desc = entry.description().toLowerCase(Locale.ROOT);
        String domain = entry.domain().toLowerCase(Locale.ROOT);
        if (table.equals(fullQuery)) {
            score += 20;
        } else if (table.contains(fullQuery)) {
            score += 12;
        }
        if (desc.contains(fullQuery)) {
            score += 10;
        }
        if (domain.contains(fullQuery)) {
            score += 4;
        }
        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            if (table.contains(token)) {
                score += 5;
            }
            if (desc.contains(token)) {
                score += 4;
            }
            if (domain.contains(token)) {
                score += 2;
            }
        }
        return score;
    }

    private static List<String> tokenize(String query) {
        String normalized = query.replaceAll("[\\s,，、/]+", " ").trim();
        if (normalized.isEmpty()) {
            return List.of();
        }
        return List.of(normalized.split("\\s+"));
    }

    /** 按 scopeKey 缓存索引 */
    public static final class Cache {
        private static final ConcurrentHashMap<String, SchemaIndex> INDEX = new ConcurrentHashMap<>();

        private Cache() {}

        public static SchemaIndex getOrBuild(DbScopeResult scope) {
            if (scope == null) {
                return new SchemaIndex();
            }
            return INDEX.computeIfAbsent(scope.scopeKey(), k -> SchemaIndex.build(scope));
        }

        public static void invalidateAll() {
            INDEX.clear();
        }
    }
}
