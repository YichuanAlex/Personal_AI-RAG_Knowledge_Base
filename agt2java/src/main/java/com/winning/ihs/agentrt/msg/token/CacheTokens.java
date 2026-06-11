package com.winning.ihs.agentrt.msg.token;

/**
 * Cache token statistics — mirrors TS tokens.cache object.
 * Canonical definition merged from MessageV2 and MessagePart.
 */
// 缓存令牌统计，对应 TS 侧的 tokens.cache 对象，合并了 MessageV2 和 MessagePart 的定义
public class CacheTokens {
    private int read; // 缓存读取的令牌数
    private int write; // 缓存写入的令牌数

    public CacheTokens() { }

    public CacheTokens(int read, int write) {
        this.read = read;
        this.write = write;
    }

    public int getRead() { return read; }
    public void setRead(int read) { this.read = read; }
    public int getWrite() { return write; }
    public void setWrite(int write) { this.write = write; }

    // 构建器模式入口
    public static CacheTokensBuilder builder() { return new CacheTokensBuilder(); }

    // 缓存令牌的构建器类
    public static class CacheTokensBuilder {
        private int read; // 待构建的缓存读取令牌数
        private int write; // 待构建的缓存写入令牌数

        public CacheTokensBuilder read(int read) { this.read = read; return this; }
        public CacheTokensBuilder write(int write) { this.write = write; return this; }
        public CacheTokens build() { return new CacheTokens(read, write); }
    }
}