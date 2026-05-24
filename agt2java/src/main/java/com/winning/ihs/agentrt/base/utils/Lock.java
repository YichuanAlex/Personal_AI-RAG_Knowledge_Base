package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内按 key 划分的读写锁（async / CompletableFuture-based），写者优先以避免饥饿。
 * Mirrors TS Lock.ts 1:1.
 */
public class Lock {

    private static final Logger log = LoggerFactory.getLogger(Lock.class);

    // 全局锁状态映射表
    private static final ConcurrentHashMap<String, LockState> locks = new ConcurrentHashMap<>();

    /** 获取指定 key 的锁状态（不存在则创建） */
    private static LockState get(String key) {
        return locks.computeIfAbsent(key, k -> new LockState());
    }

    /** 处理等待队列：写者优先，依次释放等待的写者或读者 */
    private static void process(String key) {
        LockState lock = locks.get(key);
        if (lock == null || lock.writer || lock.readers > 0) return;

        if (lock.waitingWriters.size() > 0) {
            Runnable nextWriter = lock.waitingWriters.remove(0);
            nextWriter.run();
            return;
        }

        while (lock.waitingReaders.size() > 0) {
            Runnable nextReader = lock.waitingReaders.remove(0);
            nextReader.run();
        }

        if (lock.readers == 0 && !lock.writer
                && lock.waitingReaders.isEmpty() && lock.waitingWriters.isEmpty()) {
            locks.remove(key);
        }
    }

    /**
     * 获取读锁：close 时释放；与写互斥，多读可并发。
     * 返回 AutoCloseable，可用 try-with-resources 或手动 close()。
     */
    public static CompletableFuture<AutoCloseable> read(String key) {
        LockState lock = get(key);
        CompletableFuture<AutoCloseable> result = new CompletableFuture<>();

        if (!lock.writer && lock.waitingWriters.isEmpty()) {
            lock.readers++;
            result.complete(() -> {
                lock.readers--;
                process(key);
            });
        } else {
            lock.waitingReaders.add(() -> {
                lock.readers++;
                result.complete(() -> {
                    lock.readers--;
                    process(key);
                });
            });
        }

        return result;
    }

    /**
     * 获取写锁：独占，与所有读互斥。
     * 返回 AutoCloseable，可用 try-with-resources 或手动 close()。
     */
    public static CompletableFuture<AutoCloseable> write(String key) {
        LockState lock = get(key);
        CompletableFuture<AutoCloseable> result = new CompletableFuture<>();

        if (!lock.writer && lock.readers == 0) {
            lock.writer = true;
            result.complete(() -> {
                lock.writer = false;
                process(key);
            });
        } else {
            lock.waitingWriters.add(() -> {
                lock.writer = true;
                result.complete(() -> {
                    lock.writer = false;
                    process(key);
                });
            });
        }

        return result;
    }

    // ===== LockState 内部类 =====

    /** 锁状态：记录当前读者数、写者标志和等待队列 */
    private static class LockState {
        int readers = 0; // 当前活跃读者数
        boolean writer = false; // 是否有活跃写者
        final java.util.ArrayList<Runnable> waitingReaders = new java.util.ArrayList<>(); // 等待读锁的队列
        final java.util.ArrayList<Runnable> waitingWriters = new java.util.ArrayList<>(); // 等待写锁的队列
    }
}