package com.winning.ihs.agentrt.core.skills;

/**
    * 技能模块异常类 — 定义技能解析和加载过程中可能抛出的两种异常：
    * <ul>
    * <li>{@link InvalidError} — SKILL.md 文件格式无效（无法读取、YAML 损坏、缺少名称等）</li>
    * <li>{@link NameMismatchError} — frontmatter 中声明的 name 与文件路径推断的 name 不一致</li>
    * </ul>
    * 这两个异常都是 RuntimeException（非受检异常），由 SkillFileParser 在解析失败时抛出
    * SkillScanner 在扫描时捕获并记录 warn 日志（不中断整体扫描流程）
 */
public class SkillErrors {

    /**
        * 技能文件无效异常 — 当 SKILL.md 无法读取、YAML 格式损坏或缺少必要字段时抛出
        * 包含文件路径和具体错误信息，方便定位问题文件
     */
    public static class InvalidError extends RuntimeException {
        /** 出错的文件绝对路径 */
        private final String path;
        /** 具体错误描述（不含路径前缀） */
        private final String errorMessage;

        /**
            * @param path         出错的文件路径
            * @param errorMessage 具体错误描述
         */
        public InvalidError(String path, String errorMessage) {
            // super 消息格式：path: errorMessage，方便日志直接展示
            super(path + ": " + errorMessage);
            this.path = path;
            this.errorMessage = errorMessage;
        }

        public String getPath() { return path; }
        public String getErrorMessage() { return errorMessage; }
    }

    /**
        * 技能名称不匹配异常 — 当 SKILL.md frontmatter 中声明的 name 字段
        * 与根据文件路径推断出的名称不一致时抛出
        * <p>
        * 推断规则：SKILL.md → 取父目录名；xxx.skill.md → 取文件名去掉后缀
        * 此检查确保技能名称在文件和元数据之间保持一致，避免混淆
     */
    public static class NameMismatchError extends RuntimeException {
        /** 出错的文件路径 */
        private final String path;
        /** 从文件路径推断出的期望名称 */
        private final String expected;
        /** frontmatter 中声明的实际名称 */
        private final String actual;

        /**
            * @param path     出错的文件路径
            * @param expected 从文件路径推断的名称
            * @param actual   frontmatter 中声明的名称
         */
        public NameMismatchError(String path, String expected, String actual) {
            super(path + ": expected name '" + expected + "' but got '" + actual + "'");
            this.path = path;
            this.expected = expected;
            this.actual = actual;
        }

        public String getPath() { return path; }
        public String getExpected() { return expected; }
        public String getActual() { return actual; }
    }
}