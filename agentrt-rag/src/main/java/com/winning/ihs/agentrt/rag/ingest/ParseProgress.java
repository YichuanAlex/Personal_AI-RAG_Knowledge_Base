package com.winning.ihs.agentrt.rag.ingest;

/**
 * 页级解析进度回调 —— 通过 ThreadLocal 在摄入线程内传递,避免污染 RagService/IngestionPipeline 签名。
 *
 * <p>用法:调用方(如异步 Job)在执行摄入前 {@link #set} 一个回调,PaddleOcrVlEngine 逐页回调
 * {@link Listener#onPage}。摄入结束后调用方 {@link #clear}。</p>
 *
 * <p>单线程摄入场景安全。跨线程不共享。</p>
 */
public final class ParseProgress {

    public record BlockEvent(
            String type,
            String docId,
            int page,
            String blockType,
            double[] bbox,
            String markdown,
            String html,
            String imagePath,
            double confidence,
            long at
    ) {}

    @FunctionalInterface
    public interface Listener {
        /** @param page 当前完成页(1-based) @param total 总页数 @param chars 该页识别字符数 */
        void onPage(int page, int total, int chars);
    }

    @FunctionalInterface
    public interface EventListener {
        void onEvent(BlockEvent event);
    }

    private static final ThreadLocal<Listener> HOLDER = new ThreadLocal<>();
    private static final ThreadLocal<EventListener> EVENT_HOLDER = new ThreadLocal<>();

    private ParseProgress() {}

    public static void set(Listener listener) { HOLDER.set(listener); }

    public static void setEventListener(EventListener listener) { EVENT_HOLDER.set(listener); }

    public static void clear() { HOLDER.remove(); EVENT_HOLDER.remove(); }

    static void report(int page, int total, int chars) {
        Listener l = HOLDER.get();
        if (l != null) {
            try { l.onPage(page, total, chars); } catch (Exception ignored) {}
        }
    }

    public static void event(String type, String docId, int page, String blockType,
                             double[] bbox, String markdown, String html,
                             String imagePath, double confidence) {
        EventListener l = EVENT_HOLDER.get();
        if (l != null) {
            try {
                l.onEvent(new BlockEvent(type, docId, page, blockType, bbox, markdown, html,
                        imagePath, confidence, System.currentTimeMillis()));
            } catch (Exception ignored) {}
        }
    }
}
