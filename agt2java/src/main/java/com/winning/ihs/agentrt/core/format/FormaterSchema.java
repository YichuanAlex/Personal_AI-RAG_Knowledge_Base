package com.winning.ihs.agentrt.core.format;


/**
 * 格式化器 Schema 类型定义 — 对应 TS 端 agent/formater/FormaterSchema.ts。
 */
public class FormaterSchema {

    /** 格式化器信息 Schema */
    public static class FormaterInfo {
        private String language;       // 目标语言
        private String command;        // 格式化命令
    

        /** 默认无参构造器 */
        public FormaterInfo() { }

        /** 指定语言的构造器 */
        public FormaterInfo(String language) {
            this.language = language;
        }

        public String getLanguage() { return this.language; }

        public void setLanguage(String language) { this.language = language; }

    public String getCommand() { return command; }
}

    /** 格式化器选项 Schema */
    public static class FormaterOptions {
        private boolean tabWidth;         // 是否使用制表符宽度
        private boolean semi;             // 是否使用分号
        private boolean singleQuote;      // 是否使用单引号
    

        /** 默认无参构造器 */
        public FormaterOptions() { }

        /** 指定制表符宽度的构造器 */
        public FormaterOptions(boolean tabWidth) {
            this.tabWidth = tabWidth;
        }

        public boolean isTabWidth() { return this.tabWidth; }

        public void setTabWidth(boolean tabWidth) { this.tabWidth = tabWidth; }

    public boolean isSemi() { return semi; }
    public boolean isSingleQuote() { return singleQuote; }
}


}