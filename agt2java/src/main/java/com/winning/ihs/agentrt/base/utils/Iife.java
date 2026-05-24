package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 立即执行函数表达式（IIFE）的显式封装。
 * Mirrors TS Iife.ts 1:1.
 *
 * 在模块顶层或表达式位置需要「先算一块再取值」时使用，避免多写一层临时变量。
 */
public class Iife {

    private static final Logger log = LoggerFactory.getLogger(Iife.class);

    /**
     * 立即执行给定无参函数并返回其返回值。
     *
     * @param fn 要执行的 Supplier
     */
    public static <T> T run(Supplier<T> fn) {
        return fn.get();
    }

    /** 便捷别名：iife = run（对齐 TS export const iife = Iife.run） */
    public static <T> T iife(Supplier<T> fn) {
        return run(fn);
    }
}