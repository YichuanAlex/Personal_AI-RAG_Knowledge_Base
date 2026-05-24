package com.winning.ihs.agentrt.core.skills;

/**
 * 技能错误类型 — 定义技能解析和校验过程中的两种异常类型：
 * - InvalidError: SKILL.md frontmatter 解析失败或校验错误
 * - NameMismatchError: SKILL.md name 字段与目录名称不匹配
 */
public class SkillErrors {

    /**
     * SKILL.md frontmatter 解析失败或校验错误。
     */
    public static class InvalidError extends RuntimeException {
        private final String path;
        private final String message;

        public InvalidError(String path, String message) {
            super("Skill invalid: " + path + " — " + message);
            this.path = path;
            this.message = message;
        }

        public String getPath() { return path; }
        public String getErrorMessage() { return message; }
    }

    /**
     * SKILL.md name 字段与目录名称不匹配。
     */
    public static class NameMismatchError extends RuntimeException {
        private final String path;
        private final String expected;
        private final String actual;

        public NameMismatchError(String path, String expected, String actual) {
            super("Skill name mismatch at " + path + ": expected '" + expected + "', got '" + actual + "'");
            this.path = path;
            this.expected = expected;
            this.actual = actual;
        }

        public String getPath() { return path; }
        public String getExpected() { return expected; }
        public String getActual() { return actual; }
    }
}