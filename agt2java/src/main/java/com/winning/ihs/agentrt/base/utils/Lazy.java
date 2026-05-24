package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 惰性求值工厂。
 * Mirrors TS Lazy.ts 1:1.
 *
 * 首次访问时执行工厂函数并缓存结果；支持 reset 丢弃缓存以便重新计算。
 */
public class Lazy {

    private static final Logger log = LoggerFactory.getLogger(Lazy.class);

    /**
     * 创建惰性取值对象：第一次调用 get() 时执行 fn 并缓存返回值。
     *
     * @param fn 无参工厂
     * @return LazyValue，附带 get()/reset()/isInitialized()
     */
    public static <T> LazyValue<T> value(Supplier<T> fn) {
        return new LazyValue<>(fn);
    }

    /** 便捷别名：lazy = value（对齐 TS export const lazy = Lazy.value） */
    public static <T> LazyValue<T> lazy(Supplier<T> fn) {
        return value(fn);
    }

    // ===== LazyValue 内部类 =====

    /** 惰性取值容器：首次访问时执行工厂函数并缓存结果 */
    public static class LazyValue<T> {
        private final Supplier<T> factory; // 工厂函数
        private T value; // 缓存值
        private boolean loaded; // 是否已加载

        LazyValue(Supplier<T> factory) {
            this.factory = factory;
            this.loaded = false;
        }

        /**
         * 获取值：首次调用时执行工厂函数并缓存，后续直接返回缓存值。
         */
        public T get() {
            if (loaded) return value;
            loaded = true;
            value = factory.get();
            return value;
        }

        /**
         * 丢弃缓存，下次 get() 时重新计算。
         */
        public void reset() {
            loaded = false;
            value = null;
        }

        /**
         * 是否已初始化（即工厂函数是否已执行过）。
         */
        public boolean isInitialized() {
            return loaded;
        }
    }
}