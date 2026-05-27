package com.winning.ihs.agentrt.core.skillsnew;

/**
 * 技能模块异常类 — 包含 InvalidError（解析失败）和 NameMismatchError（名称不匹配）。
 */
public class SkillErrorsV2 {

    public static class InvalidError extends RuntimeException {
        private final String path;
        private final String errorMessage;

        public InvalidError(String path, String errorMessage) {
            super(path + ": " + errorMessage);
            this.path = path;
            this.errorMessage = errorMessage;
        }

        public String getPath() { return path; }
        public String getErrorMessage() { return errorMessage; }
    }

    public static class NameMismatchError extends RuntimeException {
        private final String path;
        private final String expected;
        private final String actual;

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