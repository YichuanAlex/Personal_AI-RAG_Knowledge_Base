package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.*;

import java.util.*;

/**
 * 层次结构感知分块器 —— 移植 Docling HybridChunker + Haystack HierarchicalDocumentSplitter 控制流。
 *
 * <p>核心逻辑：
 * <ol>
 *   <li>structure-first：按 blocks 的 headingPath 建 parent-child 树</li>
 *   <li>tokenizer-aware refinement：用 chars/3 估算，超过 maxTokensHardLimit 才 split</li>
 *   <li>undersized peer merge：相邻 chunk 若 headingPath 精确相等且合并后不超限则合并</li>
 *   <li>table 保留行完整性，split 后重复表头</li>
 *   <li>header/footer 独立 chunk，标记 role 不污染正文</li>
 * </ol>
 */
public class HierarchicalChunker implements RagChunker {

    private static final int CHARS_PER_TOKEN = 3;

    @Override
    public List<Chunk> chunk(ParsedDocument doc, ChunkOptions options) {
        return new FixedSizeChunker().chunk(doc, options);
    }

    @Override
    public List<HierarchicalChunk> chunk(ParsedArtifact artifact, ChunkOptions options) {
        List<DocumentBlock> blocks = artifact.blocks();
        if (blocks == null || blocks.isEmpty()) {
            return RagChunker.super.chunk(artifact, options);
        }

        int maxTokens = options.effectiveMaxTokens();
        int maxChars = maxTokens * CHARS_PER_TOKEN;
        int overlapChars = (int) (maxChars * options.forcedSplitOverlapRatio());

        // Step 1: build parent-child tree by headingPath
        List<SectionNode> sections = buildSectionTree(blocks, options);

        // Step 2: flatten sections into HierarchicalChunks
        List<HierarchicalChunk> chunks = new ArrayList<>();
        int seq = 0;
        for (SectionNode section : sections) {
            seq = flattenSection(section, chunks, seq, maxChars, overlapChars, options, null);
        }

        // Step 3: merge undersized peers with matching headingPath
        if (options.hierarchicalEnabled()) {
            chunks = mergePeerChunks(chunks, maxChars, options);
        }

        // Step 4: assign parent/child relationships
        chunks = assignParentChild(chunks);

        return chunks;
    }

    // ========== internal data structures ==========

    static class SectionNode {
        final DocumentBlock headingBlock;
        final List<DocumentBlock> contentBlocks;
        final List<SectionNode> children;
        final List<String> headingPath;
        final int level;

        SectionNode(DocumentBlock headingBlock, List<String> headingPath, int level) {
            this.headingBlock = headingBlock;
            this.headingPath = headingPath;
            this.level = level;
            this.contentBlocks = new ArrayList<>();
            this.children = new ArrayList<>();
        }
    }

    // ========== tree construction ==========

    List<SectionNode> buildSectionTree(List<DocumentBlock> blocks, ChunkOptions options) {
        List<DocumentBlock> ordered = blocks.stream()
                .filter(b -> b.quality() != DocumentBlock.BlockQuality.REJECTED)
                .sorted(Comparator.comparingInt(DocumentBlock::pageNumber)
                        .thenComparingInt(DocumentBlock::order))
                .toList();

        // derive headingPath for each block if not already populated
        List<List<String>> derivedPaths = deriveHeadingPaths(ordered);

        SectionNode root = new SectionNode(null, List.of(), 0);
        // 章节栈: occurrence-based —— 每个 HEADING 新建 SectionNode, 绝不按标题文本复用历史节点。
        // 修复历史 bug: findChildByHeading 按 text equality 跨非连续位置合并 section,
        // 导致跨页/跨章节内容被聚合进同一父子树。
        List<SectionNode> secStack = new ArrayList<>();
        secStack.add(root);
        // 页眉/页脚/页码: 每块独立成节, 不再拼成整篇一个 virtual chunk(样板污染)。
        List<SectionNode> boilerplate = new ArrayList<>();

        for (int i = 0; i < ordered.size(); i++) {
            DocumentBlock block = ordered.get(i);
            List<String> path = derivedPaths.get(i);

            if (block.type() == DocumentBlock.BlockType.HEADING) {
                int level = headingLevelOf(block);
                while (secStack.size() > 1
                        && secStack.get(secStack.size() - 1).level >= level) {
                    secStack.remove(secStack.size() - 1);
                }
                SectionNode node = new SectionNode(block, path, level);
                secStack.get(secStack.size() - 1).children.add(node);
                secStack.add(node);
            } else if (block.type() == DocumentBlock.BlockType.HEADER
                    || block.type() == DocumentBlock.BlockType.FOOTER
                    || block.type() == DocumentBlock.BlockType.PAGE_NUMBER) {
                if (options.keepHeaderFooterBlocks()) {
                    SectionNode b = new SectionNode(null, List.of(), 0);
                    b.contentBlocks.add(block);
                    boilerplate.add(b);
                }
            } else {
                secStack.get(secStack.size() - 1).contentBlocks.add(block);
            }
        }

        List<SectionNode> flat = new ArrayList<>();
        flattenTree(root, flat);
        // root 直挂内容(第一个标题之前的正文)独立成节
        if (!root.contentBlocks.isEmpty()) {
            SectionNode pre = new SectionNode(null, List.of(), 0);
            pre.contentBlocks.addAll(root.contentBlocks);
            flat.add(0, pre);
        }
        // 样板块追加在末尾, 各自独立, 便于下游按 blockRole 过滤
        flat.addAll(boilerplate);
        return flat;
    }

    List<List<String>> deriveHeadingPaths(List<DocumentBlock> ordered) {
        List<List<String>> paths = new ArrayList<>(ordered.size());
        // 按 heading level 维护的栈: 遇 level=N 标题先弹出所有 level>=N 的祖先, 再压栈。
        // 修复历史 bug: 原实现只 append 从不 pop, 导致 headingPath 跨页单调累积、
        // 正文/页脚型标题永久污染后续所有 chunk。
        List<Integer> levelStack = new ArrayList<>();
        List<String> textStack = new ArrayList<>();

        for (DocumentBlock block : ordered) {
            // 上游 parser 已提供 headingPath 时优先采用(如 Docling/DOCX)。
            if (block.headingPath() != null && !block.headingPath().isEmpty()) {
                paths.add(block.headingPath());
                if (block.type() == DocumentBlock.BlockType.HEADING) {
                    levelStack.clear();
                    textStack.clear();
                    int lvl = 1;
                    for (String h : block.headingPath()) {
                        levelStack.add(lvl++);
                        textStack.add(h);
                    }
                }
            } else if (block.type() == DocumentBlock.BlockType.HEADING) {
                int level = headingLevelOf(block);
                String headingText = block.text() != null ? block.text() : "";
                while (!levelStack.isEmpty() && levelStack.get(levelStack.size() - 1) >= level) {
                    levelStack.remove(levelStack.size() - 1);
                    textStack.remove(textStack.size() - 1);
                }
                levelStack.add(level);
                textStack.add(headingText);
                paths.add(new ArrayList<>(textStack));
            } else {
                paths.add(new ArrayList<>(textStack));
            }
        }
        return paths;
    }

    /** 读取 block 的标题层级(metadata.headingLevel)。缺省视为 2(章节级),保证单调不累积。 */
    static int headingLevelOf(DocumentBlock block) {
        if (block.metadata() != null) {
            String lvl = block.metadata().get("headingLevel");
            if (lvl != null && !lvl.isBlank()) {
                try {
                    int v = Integer.parseInt(lvl.trim());
                    if (v > 0) return v;
                } catch (NumberFormatException ignore) { }
            }
        }
        return 2;
    }

    private void flattenTree(SectionNode node, List<SectionNode> result) {
        for (SectionNode child : node.children) {
            result.add(child);
            flattenTree(child, result);
        }
    }

    // ========== chunking ==========

    private int flattenSection(SectionNode section, List<HierarchicalChunk> chunks,
                                int seq, int maxChars, int overlapChars,
                                ChunkOptions options, String parentChunkId) {
        String headingPrefix = buildHeadingPrefix(section.headingPath);

        // 只发射本 section 自身的内容块。
        // 修复历史 bug: 原实现把 child.contentBlocks 并入父 section 一起发射,
        // 而子 section 又在 flat 列表中独立发射, 造成同一正文重复入库(near-duplicate)。
        // 父子上下文由 assignParentChild + 检索期 small-to-big 负责, 不靠发射期复制。
        List<DocumentBlock> allContent = new ArrayList<>(section.contentBlocks);

        // Empty section with heading: emit placeholder
        if (allContent.isEmpty() && section.headingBlock != null && options.hierarchicalEnabled()) {
            String headingContent = section.headingBlock.markdown() != null
                    ? section.headingBlock.markdown() : "";
            chunks.add(new HierarchicalChunk(
                    seq++, headingContent, null,
                    estimateTokens(headingContent), Map.of(),
                    null, List.of(), section.level,
                    section.headingPath, List.of(), null,
                    section.headingBlock != null ? section.headingBlock.pageNumber() : 0,
                    null
            ));
            return seq;
        }
        if (allContent.isEmpty()) return seq;

        // Group blocks, processing tables separately
        List<DocumentBlock> currentGroup = new ArrayList<>();
        for (DocumentBlock block : allContent) {
            if (block.type() == DocumentBlock.BlockType.TABLE) {
                seq = flushTextGroup(currentGroup, chunks, seq, maxChars, overlapChars,
                        options, section, headingPrefix);
                currentGroup.clear();
                seq = processTable(block, chunks, seq, maxChars, options, section, headingPrefix);
            } else {
                currentGroup.add(block);
            }
        }
        if (!currentGroup.isEmpty()) {
            seq = flushTextGroup(currentGroup, chunks, seq, maxChars, overlapChars,
                    options, section, headingPrefix);
        }
        return seq;
    }

    private int flushTextGroup(List<DocumentBlock> blocks, List<HierarchicalChunk> chunks,
                                int seq, int maxChars, int overlapChars,
                                ChunkOptions options, SectionNode section,
                                String headingPrefix) {
        if (blocks.isEmpty()) return seq;

        StringBuilder combined = new StringBuilder();
        for (DocumentBlock b : blocks) {
            String md = b.markdown();
            if (md != null) combined.append(md).append("\n\n");
        }
        String text = combined.toString().trim();
        if (text.isEmpty()) return seq;

        List<String> regionIds = new ArrayList<>();
        int pageNo = 0;
        double[] bbox = null;
        for (DocumentBlock b : blocks) {
            if (b.id() != null) regionIds.add(b.id());
            // 取首个有效页码作为 chunk 主位置(修复 last-block-wins 导致 provenance 页码错乱)
            if (pageNo == 0 && b.pageNumber() > 0) pageNo = b.pageNumber();
            if (bbox == null && b.bbox() != null) bbox = b.bbox();
        }
        // 传播 blockRole(header/footer/page_number), 供检索期按角色隔离样板 chunk
        Map<String, String> chunkMeta = Map.of();
        String role = blocks.get(0).metadata() != null ? blocks.get(0).metadata().get("blockRole") : null;
        if (role != null && !role.isBlank()) {
            chunkMeta = Map.of("blockRole", role);
        }

        // Statement-aware 细粒度切分: 若本 text group 具有稳定 numbered/ordered-list 结构,
        // 拆成 Parent(章节上下文) + 每个 numbered item 独立 Evidence Child。
        // 通用规则, 不含任何医疗/指南专属硬编码。样板(header/footer)块不参与。
        if (options.hierarchicalEnabled() && (role == null || role.isBlank())) {
            List<OrderedItem> items = detectOrderedItems(text);
            if (items != null && !items.isEmpty()) {
                return flushOrderedList(items, text, chunks, seq, section, headingPrefix,
                        regionIds, bbox, pageNo);
            }
        }

        int textLen = text.length();
        if (textLen <= maxChars) {
            String content = headingPrefix + text;
            chunks.add(new HierarchicalChunk(
                    seq++, content, null,
                    estimateTokens(content), chunkMeta,
                    null, List.of(), section.level,
                    section.headingPath, regionIds, bbox, pageNo, null
            ));
        } else {
            int start = 0;
            while (start < textLen) {
                int end = Math.min(start + maxChars, textLen);
                if (end < textLen) end = findBreakPoint(text, start, end);
                String chunkText = text.substring(start, end).trim();
                if (!chunkText.isEmpty()) {
                    chunks.add(new HierarchicalChunk(
                            seq++, headingPrefix + chunkText, null,
                            estimateTokens(headingPrefix + chunkText), chunkMeta,
                            null, List.of(), section.level,
                            section.headingPath, regionIds, bbox, pageNo, null
                    ));
                }
                start = end - overlapChars;
                if (start < 0) start = 0;
                if (end >= textLen) break;
            }
        }
        return seq;
    }

    private int processTable(DocumentBlock tableBlock, List<HierarchicalChunk> chunks,
                              int seq, int maxChars, ChunkOptions options,
                              SectionNode section, String headingPrefix) {
        String md = tableBlock.markdown();
        String text = tableBlock.text();
        if (md == null && text == null) return seq;

        String content = (md != null) ? md : text;
        String[] lines = content.split("\\n");

        String headerLine = "";
        if (options.repeatTableHeader() && lines.length > 0) {
            headerLine = lines[0];
        }

        List<String> regionIds = tableBlock.id() != null ? List.of(tableBlock.id()) : List.of();
        int pageNo = tableBlock.pageNumber();
        double[] bbox = tableBlock.bbox();

        int textLen = content.length();
        if (textLen <= maxChars) {
            chunks.add(new HierarchicalChunk(
                    seq++, headingPrefix + content, null,
                    estimateTokens(headingPrefix + content), Map.of(),
                    null, List.of(), section.level,
                    section.headingPath, regionIds, bbox, pageNo, null
            ));
            return seq;
        }

        // Split by rows, repeat header
        List<String> rowLines = Arrays.asList(lines);
        List<List<String>> rowGroups = new ArrayList<>();
        List<String> currentGroup = new ArrayList<>();
        int currentSize = 0;

        for (String line : rowLines) {
            int lineLen = line.length();
            if (currentSize + lineLen > maxChars && !currentGroup.isEmpty()) {
                rowGroups.add(currentGroup);
                currentGroup = new ArrayList<>();
                if (options.repeatTableHeader() && !headerLine.isEmpty()) {
                    currentGroup.add(headerLine);
                    currentSize = headerLine.length();
                } else {
                    currentSize = 0;
                }
            }
            currentGroup.add(line);
            currentSize += lineLen;
        }
        if (!currentGroup.isEmpty()) rowGroups.add(currentGroup);

        for (List<String> group : rowGroups) {
            String groupText = headingPrefix + String.join("\n", group);
            chunks.add(new HierarchicalChunk(
                    seq++, groupText, null,
                    estimateTokens(groupText), Map.of(),
                    null, List.of(), section.level,
                    section.headingPath, regionIds, bbox, pageNo, null
            ));
        }
        return seq;
    }

    // ========== statement-aware ordered-list splitting ==========

    /** 通用有序列表项。 */
    record OrderedItem(String ordinal, int start, int end) {}

    /**
     * 通用有序列表检测。识别 line-start 的 numbered/lettered/paren marker,
     * 无任何领域专属规则。仅当满足最小项数 + 序列质量 + 平均长度时返回, 否则 null。
     */
    static List<OrderedItem> detectOrderedItems(String text) {
        if (text == null || text.length() < 24) return null;

        // 逐族探测: numeric / paren-numeric / alpha, 取项数最多且质量达标的一族。
        List<OrderedItem> best = null;
        int bestFamily = -1;
        for (int family = 0; family < 3; family++) {
            List<int[]> hits = new ArrayList<>();   // [lineStartOffset, markerEndOffset, ordinalValue]
            List<String> ordinals = new ArrayList<>();
            int pos = 0;
            int len = text.length();
            while (pos < len) {
                int lineStart = pos;
                int lineEnd = text.indexOf('\n', pos);
                if (lineEnd < 0) lineEnd = len;
                // 跳过行首空白
                int s = lineStart;
                while (s < lineEnd && (text.charAt(s) == ' ' || text.charAt(s) == '\t'
                        || text.charAt(s) == '　')) s++;
                String[] parsed = matchMarker(text, s, lineEnd, family);
                if (parsed != null) {
                    hits.add(new int[]{lineStart, Integer.parseInt(parsed[1])});
                    ordinals.add(parsed[0]);
                }
                pos = lineEnd + 1;
            }
            if (hits.size() < 3) continue;
            if (!sequenceLooksOrdered(ordinals, family)) continue;
            // 平均项长度守卫: 避免把表格数字列 / 目录页码误判为列表
            List<OrderedItem> items = new ArrayList<>();
            double totalLen = 0;
            for (int i = 0; i < hits.size(); i++) {
                int itemStart = hits.get(i)[0];
                int itemEnd = (i + 1 < hits.size()) ? hits.get(i + 1)[0] : text.length();
                items.add(new OrderedItem(ordinals.get(i), itemStart, itemEnd));
                totalLen += (itemEnd - itemStart);
            }
            double avg = totalLen / items.size();
            if (avg < 12) continue;
            // 列表须覆盖本 group 主体(首项之前的前言不宜过长)
            int preamble = items.get(0).start();
            if (preamble > text.length() * 0.6) continue;
            if (best == null || items.size() > best.size()) {
                best = items;
                bestFamily = family;
            }
        }
        return best;
    }

    /**
     * 尝试匹配单个行首 marker。family: 0=numeric(1. / 1、/ 1．/ 1)) 1=paren((1)/（1）) 2=alpha(A. / a.)。
     * 返回 [ordinalText, markerEndOffsetString] 或 null。禁止把小数/年份/版本号当 marker。
     */
    private static String[] matchMarker(String text, int s, int lineEnd, int family) {
        if (s >= lineEnd) return null;
        char c0 = text.charAt(s);
        if (family == 0) {
            int i = s;
            while (i < lineEnd && Character.isDigit(text.charAt(i))) i++;
            int digits = i - s;
            if (digits < 1 || digits > 3) return null;            // 4+ 位 → 年份/编号, 排除
            if (i >= lineEnd) return null;
            char delim = text.charAt(i);
            if (delim != '.' && delim != '、' && delim != '．' && delim != ')' && delim != '）') return null;
            int after = i + 1;
            // marker 后必须是空白 + 正文(排除 "13.5" 这类小数: '.' 后直接数字无空格)
            if (after >= lineEnd) return null;
            char an = text.charAt(after);
            if (an != ' ' && an != '\t' && an != '　') return null;
            int b = after;
            while (b < lineEnd && (text.charAt(b) == ' ' || text.charAt(b) == '\t' || text.charAt(b) == '　')) b++;
            if (b >= lineEnd) return null;
            return new String[]{text.substring(s, i), String.valueOf(i + 1)};
        } else if (family == 1) {
            if (c0 != '(' && c0 != '（') return null;
            int i = s + 1;
            int ds = i;
            while (i < lineEnd && Character.isDigit(text.charAt(i))) i++;
            if (i == ds || i - ds > 3) return null;
            if (i >= lineEnd) return null;
            char close = text.charAt(i);
            if (close != ')' && close != '）') return null;
            String ord = text.substring(ds, i);
            int after = i + 1;
            if (after >= lineEnd) return null;
            return new String[]{ord, String.valueOf(after)};
        } else {
            // 单个 ASCII 字母 + . / 、
            if (!((c0 >= 'A' && c0 <= 'Z') || (c0 >= 'a' && c0 <= 'z'))) return null;
            int i = s + 1;
            if (i >= lineEnd) return null;
            char delim = text.charAt(i);
            if (delim != '.' && delim != '、' && delim != '．' && delim != ')' && delim != '）') return null;
            int after = i + 1;
            if (after >= lineEnd) return null;
            char an = text.charAt(after);
            if (an != ' ' && an != '\t' && an != '　') return null;
            return new String[]{text.substring(s, s + 1), String.valueOf(i + 1)};
        }
    }

    /** 序列质量: numeric/paren 要求多数递增; alpha 要求多数按字母序递增。 */
    private static boolean sequenceLooksOrdered(List<String> ordinals, int family) {
        if (ordinals.size() < 3) return false;
        int ok = 0, cmp = 0;
        for (int i = 1; i < ordinals.size(); i++) {
            int prev, cur;
            if (family == 2) {
                prev = Character.toLowerCase(ordinals.get(i - 1).charAt(0));
                cur = Character.toLowerCase(ordinals.get(i).charAt(0));
            } else {
                try {
                    prev = Integer.parseInt(ordinals.get(i - 1));
                    cur = Integer.parseInt(ordinals.get(i));
                } catch (NumberFormatException e) { continue; }
            }
            cmp++;
            if (cur > prev) ok++;
        }
        return cmp > 0 && (double) ok / cmp >= 0.6;
    }

    /**
     * 发射 Parent(章节上下文) + 每个 item 的 Evidence Child。
     * Parent chunkLevel = section.level, Child = section.level + 1, 由 assignParentChild 自动挂接。
     * Child 保留 statement marker + 正文; heading context 放入 contextPrefix(供 embedding, 不复制进正文)。
     */
    private int flushOrderedList(List<OrderedItem> items, String text,
                                  List<HierarchicalChunk> chunks, int seq,
                                  SectionNode section, String headingPrefix,
                                  List<String> regionIds, double[] bbox, int pageNo) {
        int parentLevel = section.level;
        int childLevel = section.level + 1;

        // Parent: heading + 前言(首项之前的正文)
        String preamble = text.substring(0, items.get(0).start()).trim();
        String parentContent = headingPrefix + preamble;
        if (parentContent.isBlank()) parentContent = headingPrefix.isBlank() ? preamble : headingPrefix;
        Map<String, String> parentMeta = new LinkedHashMap<>();
        parentMeta.put("chunkRole", "parent");
        parentMeta.put("atomicChildren", String.valueOf(items.size()));
        chunks.add(new HierarchicalChunk(
                seq++, parentContent.strip().isEmpty() ? headingPrefix.strip() : parentContent, null,
                estimateTokens(parentContent), parentMeta,
                null, List.of(), parentLevel,
                section.headingPath, regionIds, bbox, pageNo, null
        ));

        // Children: 每个 numbered item 独立 primary retrieval unit
        String ctxPrefix = headingPrefix.isBlank() ? null : headingPrefix;
        for (OrderedItem it : items) {
            String body = text.substring(it.start(), it.end()).trim();
            if (body.isEmpty()) continue;
            Map<String, String> childMeta = new LinkedHashMap<>();
            childMeta.put("chunkRole", "evidence");
            childMeta.put("statementOrdinal", it.ordinal());
            chunks.add(new HierarchicalChunk(
                    seq++, body, ctxPrefix,
                    estimateTokens((ctxPrefix != null ? ctxPrefix : "") + body), childMeta,
                    null, List.of(), childLevel,
                    section.headingPath, regionIds, bbox, pageNo, null
            ));
        }
        return seq;
    }

    // ========== merge peers ==========

    List<HierarchicalChunk> mergePeerChunks(List<HierarchicalChunk> chunks, int maxChars, ChunkOptions options) {
        if (chunks.isEmpty()) return chunks;
        List<HierarchicalChunk> merged = new ArrayList<>();
        HierarchicalChunk current = chunks.get(0);
        for (int i = 1; i < chunks.size(); i++) {
            HierarchicalChunk next = chunks.get(i);
            if (canMerge(current, next, maxChars / CHARS_PER_TOKEN)) {
                String mergedContent = current.content() + "\n\n" + next.content();
                List<String> mergedRegionIds = new ArrayList<>();
                if (current.regionIds() != null) mergedRegionIds.addAll(current.regionIds());
                if (next.regionIds() != null) mergedRegionIds.addAll(next.regionIds());
                current = new HierarchicalChunk(
                        current.seq(), mergedContent, current.contextPrefix(),
                        estimateTokens(mergedContent), current.metadata(),
                        current.parentChunkId(),
                        mergeLists(current.childrenChunkIds(), next.childrenChunkIds()),
                        current.chunkLevel(), current.headingPath(),
                        mergedRegionIds,
                        current.bbox() != null ? current.bbox() : next.bbox(),
                        current.pageNo() > 0 ? current.pageNo() : next.pageNo(),
                        current.sourceSpans() != null ? current.sourceSpans() : next.sourceSpans()
                );
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }

    private boolean canMerge(HierarchicalChunk a, HierarchicalChunk b, int maxTokens) {
        // Evidence Child / Parent 是 statement-aware 细粒度单元, 绝不 peer-merge 回大块。
        if (isAtomicRole(a) || isAtomicRole(b)) return false;
        if (!listEquals(a.headingPath(), b.headingPath())) return false;
        int mergedTokens = estimateTokens(a.content() + " " + b.content());
        return mergedTokens <= maxTokens;
    }

    private static boolean isAtomicRole(HierarchicalChunk c) {
        if (c == null || c.metadata() == null) return false;
        String role = c.metadata().get("chunkRole");
        return "evidence".equals(role) || "parent".equals(role);
    }

    private boolean listEquals(List<String> a, List<String> b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!Objects.equals(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    private <T> List<T> mergeLists(List<T> a, List<T> b) {
        Set<T> set = new LinkedHashSet<>();
        if (a != null) set.addAll(a);
        if (b != null) set.addAll(b);
        return new ArrayList<>(set);
    }

    // ========== parent-child assignment ==========

    List<HierarchicalChunk> assignParentChild(List<HierarchicalChunk> chunks) {
        List<HierarchicalChunk> result = new ArrayList<>(chunks.size());
        Map<Integer, String> parentByLevel = new HashMap<>();

        for (HierarchicalChunk chunk : chunks) {
            String parentId = null;
            int level = chunk.chunkLevel();
            if (level > 0 && parentByLevel.containsKey(level - 1)) {
                parentId = parentByLevel.get(level - 1);
            }
            String chunkId = "chunk_" + chunk.seq();
            parentByLevel.put(level, chunkId);

            // Add this chunk to its parent's children list
            if (parentId != null) {
                for (int i = result.size() - 1; i >= 0; i--) {
                    HierarchicalChunk parent = result.get(i);
                    if (("chunk_" + parent.seq()).equals(parentId)) {
                        List<String> newChildren = new ArrayList<>(parent.childrenChunkIds());
                        if (!newChildren.contains(chunkId)) newChildren.add(chunkId);
                        result.set(i, new HierarchicalChunk(
                                parent.seq(), parent.content(), parent.contextPrefix(),
                                parent.tokenCount(), parent.metadata(),
                                parent.parentChunkId(), newChildren,
                                parent.chunkLevel(), parent.headingPath(),
                                parent.regionIds(), parent.bbox(), parent.pageNo(),
                                parent.sourceSpans()
                        ));
                        break;
                    }
                }
            }

            result.add(new HierarchicalChunk(
                    chunk.seq(), chunk.content(), chunk.contextPrefix(),
                    chunk.tokenCount(), chunk.metadata(),
                    parentId, chunk.childrenChunkIds(),
                    chunk.chunkLevel(), chunk.headingPath(),
                    chunk.regionIds(), chunk.bbox(), chunk.pageNo(),
                    chunk.sourceSpans()
            ));
        }
        return result;
    }

    // ========== utilities ==========

    private String buildHeadingPrefix(List<String> headingPath) {
        if (headingPath == null || headingPath.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String h : headingPath) {
            sb.append("## ").append(h).append("\n");
        }
        return sb.toString();
    }

    private int findBreakPoint(String text, int start, int end) {
        for (int i = end; i > start + (end - start) / 2; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '。' || c == '\n' || c == '！' || c == '？' || c == '!') {
                return i + 1;
            }
        }
        return end;
    }

    static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return Math.max(1, text.length() / CHARS_PER_TOKEN);
    }
}