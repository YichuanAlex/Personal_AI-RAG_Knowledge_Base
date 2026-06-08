package com.winning.ihs.agentrt.core.memory;

/**
    * 记忆分类枚举 — 四大类 + 七子类
    * 设计方案映射：
    * 身份记忆(USER_IDENTITY) / 偏好记忆(USER_PREFERENCE) → USER 大类
    * 情感记忆(EMOTION) → EMOTION 子类（短期，映射到 USER 大类扩展）
    * 事实记忆(PROJECT_FACT) / 程序记忆(PROJECT_PROCEDURE) / 项目记忆(PROJECT_OVERVIEW) → PROJECT 大类
    * 反馈记忆(FEEDBACK) → FEEDBACK 大类
    * 引用记忆(REFERENCE) → REFERENCE 大类
 */
public enum MemoryType {

    // ── 四大类 ──
    USER(0.001, "长期·身份偏好", "Who I am / What I like"),
    FEEDBACK(0.01, "短期·反馈", "What went wrong / What went right"),
    PROJECT(0.005, "中期·项目事实", "What happened / How to do it"),
    REFERENCE(0.005, "中期·引用", "Where to find things"),

    // ── 七子类 ── (parent 指向所属大类)
    USER_IDENTITY(0.001, "长期·身份", "My role, language, identity", USER),
    USER_PREFERENCE(0.001, "长期·偏好", "My likes, dislikes, style", USER),
    EMOTION(0.01, "短期·情感", "My mood, frustration, satisfaction", USER),
    PROJECT_FACT(0.005, "中期·事实", "Events, dates, decisions", PROJECT),
    PROJECT_PROCEDURE(0.005, "长期·程序", "How-to steps, deployment flows", PROJECT),
    PROJECT_OVERVIEW(0.005, "长期·项目全景", "Architecture, team conventions", PROJECT),
    FEEDBACK_DETAIL(0.01, "短期·反馈明细", "Specific corrections, praise", FEEDBACK);

    /** 衰减率 λ — 基础值，可被来源(主动/被动)额外调节 */
    private final double lambda;
    /** 中文名称 */
    private final String zh;
    /** 英文描述 */
    private final String en;
    /** 所属大类（null 表示自身是大类） */
    private final MemoryType parent;

    MemoryType(double lambda, String zh, String en) {
        this(lambda, zh, en, null);
    }

    MemoryType(double lambda, String zh, String en, MemoryType parent) {
        this.lambda = lambda;
        this.zh = zh;
        this.en = en;
        this.parent = parent;
    }

    public double getLambda() { return lambda; }
    public String getZh() { return zh; }
    public String getEn() { return en; }
    public MemoryType getParent() { return parent; }

    /** 获取所属大类（子类返回 parent，大类返回自身） */
    public MemoryType getCategory() {
        return parent != null ? parent : this;
    }

    /** 是否为大类（而非子类） */
    public boolean isCategory() {
        return parent == null;
    }

    /** 是否为子类 */
    public boolean isSubType() {
        return parent != null;
    }

    /** 四大类列表 */
    public static MemoryType[] categories() {
        return new MemoryType[]{ USER, FEEDBACK, PROJECT, REFERENCE };
    }

    /** 七子类列表 */
    public static MemoryType[] subTypes() {
        return new MemoryType[]{ USER_IDENTITY, USER_PREFERENCE, EMOTION, PROJECT_FACT, PROJECT_PROCEDURE, PROJECT_OVERVIEW, FEEDBACK_DETAIL };
    }

    /** 所有类型列表（大类 + 子类） */
    public static MemoryType[] allTypes() {
        MemoryType[] cats = categories();
        MemoryType[] subs = subTypes();
        MemoryType[] all = new MemoryType[cats.length + subs.length];
        System.arraycopy(cats, 0, all, 0, cats.length);
        System.arraycopy(subs, 0, all, cats.length, subs.length);
        return all;
    }

    /** 从路径推断记忆类型 */
    public static MemoryType inferFromPath(String path) {
        if (path == null || path.isEmpty()) return PROJECT_FACT;
        String lower = path.toLowerCase();
        // 路径含 type 关键词推断
        if (lower.contains("identity") || lower.contains("role")) return USER_IDENTITY;
        if (lower.contains("preference") || lower.contains("prefer") || lower.contains("style")) return USER_PREFERENCE;
        if (lower.contains("emotion") || lower.contains("mood") || lower.contains("feeling")) return EMOTION;
        if (lower.contains("feedback") || lower.contains("correction")) return FEEDBACK_DETAIL;
        if (lower.contains("procedure") || lower.contains("how-to") || lower.contains("deploy") || lower.contains("step")) return PROJECT_PROCEDURE;
        if (lower.contains("overview") || lower.contains("architecture") || lower.contains("convention")) return PROJECT_OVERVIEW;
        if (lower.contains("reference") || lower.contains("doc") || lower.contains("link")) return REFERENCE;
        if (lower.equals("memory")) return PROJECT_FACT; // 默认归入事实
        return PROJECT_FACT; // 不属于明确分类→归 PROJECT_FACT
    }

    /** 从内容推断记忆类型 */
    public static MemoryType inferFromContent(String content) {
        if (content == null || content.isEmpty()) return PROJECT_FACT;
        String lower = content.toLowerCase();
        // 身份推断："我是数据科学家" / "I am a ..."
        if (lower.matches(".*我是.*|.*i am a.*|.*我的角色.*|.*my role.*")) return USER_IDENTITY;
        // 偏好推断："我喜欢vim" / "I prefer ..." / "不要..."
        if (lower.matches(".*我喜欢.*|.*我讨厌.*|.*i prefer.*|.*i hate.*|.*不要.*|.*don't.*|.*always.*|.*never.*")) return USER_PREFERENCE;
        // 情感推断："今天很沮丧" / "I'm frustrated"
        if (lower.matches(".*沮丧.*|.*开心.*|.*frustrated.*|.*happy.*|.*satisfied.*|.*挫败.*")) return EMOTION;
        // 反馈推断："你回答有问题" / "这样做就对了" / "你回答错了"
        // 中文: .你.*问题. | .问题.*你. | .做得. | .对了. | .对的. | .错了. | .不对. | .别用. | .别.*mock
        // 英文: .wrong. | .right. | .correct. | .incorrect
        if (lower.matches(".*你.*问题.*|.*问题.*你.*|.*做得.*|.*对了.*|.*对的.*|.*错了.*|.*不对.*|.*别用.*|.*别.*mock.*|.*wrong.*|.*right.*|.*correct.*|.*incorrect.*")) return FEEDBACK_DETAIL;
        // 程序推断："部署流程" / "how to deploy"
        if (lower.matches(".*流程.*|.*步骤.*|.*how to.*|.*deploy.*|.*procedure.*|.*run.*")) return PROJECT_PROCEDURE;
        // 项目全景推断："架构决策" / "团队约定"
        if (lower.matches(".*架构.*|.*约定.*|.*architecture.*|.*convention.*|.*team.*")) return PROJECT_OVERVIEW;
        // 引用推断
        if (lower.matches(".*文档.*|.*链接.*|.*reference.*|.*doc.*")) return REFERENCE;
        return PROJECT_FACT; // 默认归事实
    }

    /** 从字符串名称解析（用于 API 参数） */
    public static MemoryType fromString(String name) {
        if (name == null || name.isEmpty()) return null;
        for (MemoryType t : allTypes()) {
            if (t.name().equalsIgnoreCase(name)) return t;
        }
        return null;
    }
}