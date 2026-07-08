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
                .sorted(Comparator.comparingInt(DocumentBlock::order))
                .toList();

        // derive headingPath for each block if not already populated
        List<List<String>> derivedPaths = deriveHeadingPaths(ordered);

        SectionNode root = new SectionNode(null, List.of(), 0);
        SectionNode currentSection = root;

        for (int i = 0; i < ordered.size(); i++) {
            DocumentBlock block = ordered.get(i);
            List<String> path = derivedPaths.get(i);

            if (block.type() == DocumentBlock.BlockType.HEADING) {
                currentSection = findOrCreateSection(root, path, block);
            } else if (block.type() == DocumentBlock.BlockType.HEADER
                    || block.type() == DocumentBlock.BlockType.FOOTER
                    || block.type() == DocumentBlock.BlockType.PAGE_NUMBER) {
                if (options.keepHeaderFooterBlocks()) {
                    root.contentBlocks.add(block);
                }
            } else {
                currentSection.contentBlocks.add(block);
            }
        }

        List<SectionNode> flat = new ArrayList<>();
        flattenTree(root, flat);
        // Add root's orphan content (header/footer/page_number) as virtual sections at level 0
        if (!root.contentBlocks.isEmpty()) {
            SectionNode virtual = new SectionNode(null, List.of(), 0);
            virtual.contentBlocks.addAll(root.contentBlocks);
            flat.add(virtual);
        }
        return flat;
    }

    List<List<String>> deriveHeadingPaths(List<DocumentBlock> ordered) {
        List<List<String>> paths = new ArrayList<>(ordered.size());
        List<String> headingStack = new ArrayList<>();

        for (DocumentBlock block : ordered) {
            if (block.headingPath() != null && !block.headingPath().isEmpty()) {
                paths.add(block.headingPath());
                if (block.type() == DocumentBlock.BlockType.HEADING) {
                    headingStack = new ArrayList<>(block.headingPath());
                }
            } else if (block.type() == DocumentBlock.BlockType.HEADING) {
                String headingText = block.text() != null ? block.text() : "";
                headingStack.add(headingText);
                paths.add(new ArrayList<>(headingStack));
            } else {
                paths.add(new ArrayList<>(headingStack));
            }
        }
        return paths;
    }

    private SectionNode findOrCreateSection(SectionNode root, List<String> path, DocumentBlock headingBlock) {
        SectionNode current = root;
        int depth = 0;
        for (String heading : path) {
            depth++;
            SectionNode child = findChildByHeading(current, heading);
            if (child == null) {
                child = new SectionNode(headingBlock, path.subList(0, depth), depth);
                current.children.add(child);
            }
            current = child;
        }
        return current;
    }

    private SectionNode findChildByHeading(SectionNode parent, String heading) {
        for (SectionNode child : parent.children) {
            if (child.headingBlock != null && heading.equals(child.headingBlock.text())) {
                return child;
            }
        }
        return null;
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

        // Collect all content blocks: this section's + children's
        List<DocumentBlock> allContent = new ArrayList<>(section.contentBlocks);
        for (SectionNode child : section.children) {
            allContent.addAll(child.contentBlocks);
        }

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
            if (b.pageNumber() > 0) pageNo = b.pageNumber();
            if (b.bbox() != null) bbox = b.bbox();
        }

        int textLen = text.length();
        if (textLen <= maxChars) {
            String content = headingPrefix + text;
            chunks.add(new HierarchicalChunk(
                    seq++, content, null,
                    estimateTokens(content), Map.of(),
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
                            estimateTokens(headingPrefix + chunkText), Map.of(),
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
        if (!listEquals(a.headingPath(), b.headingPath())) return false;
        int mergedTokens = estimateTokens(a.content() + " " + b.content());
        return mergedTokens <= maxTokens;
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