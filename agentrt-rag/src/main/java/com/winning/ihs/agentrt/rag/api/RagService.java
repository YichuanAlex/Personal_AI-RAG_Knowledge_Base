package com.winning.ihs.agentrt.rag.api;

import java.util.List;
import java.util.Map;

/**
 * RAG / Knowledge 门面接口 —— 主系统唯一依赖的 RAG 入口。
 * 对应 TS: knowledge_search 包装的 RAG 层。
 *
 * <p>底层 embedding / 向量库 / 切分 / 重排全部可替换，主系统零感知。</p>
 */
public interface RagService {

    /** 检索：返回排序后的知识片段。主系统只调这一个。 */
    List<KnowledgePassage> retrieve(RagQuery query);

    /** 调试检索：返回完整中间态。 */
    DebugRetrieveResult retrieveDebug(RagQuery query);

    /** 获取某文档全部 chunk 详细信息（含层级/bbox 等字段，用于 debug 端点）。 */
    List<ChunkTreeNode> listChunksFull(String docId);

    /** 摄入：把一个文档源切分、embedding、入库。供管理端/批处理调用。 */
    IngestResult ingest(IngestRequest request);

    /** 删除某知识范围（按 docId / collection / workspaceScope）。 */
    int delete(DeleteRequest request);

    /** 能力探针：embedding/向量库是否就绪（用于降级决策）。 */
    RagHealth health();

    /** 文档列表（api 包新增）：按 scope/collection/keyword 分页查询已摄入文档。 */
    List<KnowledgeDoc> listDocs(ListDocsRequest req);

    /** 获取某文档全部 chunk（用于前端文档详情渲染）。 */
    List<KnowledgeChunk> listChunks(String docId);

    // ===== 静态便捷访问（供接缝 B 在主系统注入 <knowledge> 块时使用） =====

    /** 由 RagAutoConfiguration 在装配完成后注入。接口字段隐式 final，改用 Holder 类。 */
    final class Holder {
        public static volatile RagService INSTANCE;
    }
}
