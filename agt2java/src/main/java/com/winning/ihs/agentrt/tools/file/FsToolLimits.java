package com.winning.ihs.agentrt.tools.file;

/** file/glob/grep 工具共享的资源上限，防止 OOM 与长时间 walk。 */
public final class FsToolLimits {

    private FsToolLimits() {}

    /** read 工具允许读入内存的最大文件字节数 */
    public static final long MAX_READ_FILE_BYTES = 10L * 1024 * 1024;

    /** grep 单文件最大字节数 */
    public static final long MAX_GREP_FILE_BYTES = 2L * 1024 * 1024;

    /** glob/grep 目录 walk 时最多扫描的常规文件数 */
    public static final int MAX_WALK_FILES = 50_000;

    private static volatile Integer walkFilesOverrideForTest;

    public static int maxWalkFiles() {
        Integer override = walkFilesOverrideForTest;
        return override != null ? override : MAX_WALK_FILES;
    }

    /** 测试专用：临时降低 walk 上限，避免创建数万文件。 */
    public static void setWalkFilesLimitForTest(Integer limit) {
        walkFilesOverrideForTest = limit;
    }

    public static void resetWalkFilesLimitForTest() {
        walkFilesOverrideForTest = null;
    }
}
