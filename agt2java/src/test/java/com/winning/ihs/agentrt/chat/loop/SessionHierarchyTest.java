package com.winning.ihs.agentrt.chat.loop;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * SessionHierarchy 单元测试 — 验证 P0-3 父子会话层级管理
    * 验证:
    * 1. register / unregister 基本操作
    * 2. getChildren / getParent 查询
    * 3. getAllDescendants 递归收集
    * 4. getDepth 深度计算
    * 5. 并发安全性
 */
class SessionHierarchyTest {

    @BeforeEach
    void reset() {
        SessionHierarchy.INSTANCE.clear();
    }

    @Nested
    class RegisterUnregister {

        @Test
        void registerCreatesParentChildRelationship() {
            SessionHierarchy.INSTANCE.register("parent-1", "child-1");

            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-1"))
                    .containsExactly("child-1");
            assertThat(SessionHierarchy.INSTANCE.getParent("child-1"))
                    .isEqualTo("parent-1");
        }

        @Test
        void registerMultipleChildren() {
            SessionHierarchy.INSTANCE.register("parent-1", "child-1");
            SessionHierarchy.INSTANCE.register("parent-1", "child-2");
            SessionHierarchy.INSTANCE.register("parent-1", "child-3");

            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-1"))
                    .containsExactlyInAnyOrder("child-1", "child-2", "child-3");
        }

        @Test
        void unregisterRemovesChildRelationship() {
            SessionHierarchy.INSTANCE.register("parent-1", "child-1");
            SessionHierarchy.INSTANCE.unregister("child-1");

            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-1")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("child-1")).isNull();
        }

        @Test
        void unregisterClearsBothParentAndChildRoles() {
            // child-2 既是 child-1 的子会话，也是 child-3 的父会话
            SessionHierarchy.INSTANCE.register("child-1", "child-2");
            SessionHierarchy.INSTANCE.register("child-2", "child-3");

            SessionHierarchy.INSTANCE.unregister("child-2");

            assertThat(SessionHierarchy.INSTANCE.getChildren("child-1")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("child-2")).isNull();
            assertThat(SessionHierarchy.INSTANCE.getChildren("child-2")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("child-3")).isNull();
        }

        @Test
        void unregisterNullSessionIdIsNoOp() {
            SessionHierarchy.INSTANCE.unregister(null); // 不应抛异常
        }

        @Test
        void registerNullIdsAreIgnored() {
            SessionHierarchy.INSTANCE.register(null, "child");
            SessionHierarchy.INSTANCE.register("parent", null);

            assertThat(SessionHierarchy.INSTANCE.getChildren("parent")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("child")).isNull();
        }

        @Test
        void unregisterLastChildRemovesParentEntry() {
            SessionHierarchy.INSTANCE.register("parent-1", "child-1");
            SessionHierarchy.INSTANCE.unregister("child-1");

            // parent-1 不再存在于 parentToChildren 中
            assertThat(SessionHierarchy.INSTANCE.getChildren("parent-1")).isEmpty();
        }
    }

    @Nested
    class GetAllDescendants {

        @Test
        void emptyForLeafSession() {
            SessionHierarchy.INSTANCE.register("parent", "child");

            assertThat(SessionHierarchy.INSTANCE.getAllDescendants("child")).isEmpty();
        }

        @Test
        void collectsDirectChildren() {
            SessionHierarchy.INSTANCE.register("root", "a");
            SessionHierarchy.INSTANCE.register("root", "b");

            assertThat(SessionHierarchy.INSTANCE.getAllDescendants("root"))
                    .containsExactlyInAnyOrder("a", "b");
        }

        @Test
        void collectsTransitiveDescendants() {
            // root -> a -> a1, a2
            // root -> b -> b1
            SessionHierarchy.INSTANCE.register("root", "a");
            SessionHierarchy.INSTANCE.register("root", "b");
            SessionHierarchy.INSTANCE.register("a", "a1");
            SessionHierarchy.INSTANCE.register("a", "a2");
            SessionHierarchy.INSTANCE.register("b", "b1");

            Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants("root");
            assertThat(descendants)
                    .containsExactlyInAnyOrder("a", "b", "a1", "a2", "b1");
        }

        @Test
        void handlesDeepNesting() {
            // root -> l1 -> l2 -> l3 -> l4
            SessionHierarchy.INSTANCE.register("root", "l1");
            SessionHierarchy.INSTANCE.register("l1", "l2");
            SessionHierarchy.INSTANCE.register("l2", "l3");
            SessionHierarchy.INSTANCE.register("l3", "l4");

            Set<String> descendants = SessionHierarchy.INSTANCE.getAllDescendants("root");
            assertThat(descendants)
                    .containsExactlyInAnyOrder("l1", "l2", "l3", "l4");
        }

        @Test
        void emptyForUnknownSession() {
            assertThat(SessionHierarchy.INSTANCE.getAllDescendants("unknown")).isEmpty();
        }
    }

    @Nested
    class GetDepth {

        @Test
        void rootSessionHasDepthZero() {
            // 未注册的会话视为顶层
            assertThat(SessionHierarchy.INSTANCE.getDepth("root")).isEqualTo(0);
        }

        @Test
        void directChildHasDepthOne() {
            SessionHierarchy.INSTANCE.register("root", "child");
            assertThat(SessionHierarchy.INSTANCE.getDepth("child")).isEqualTo(1);
        }

        @Test
        void grandChildHasDepthTwo() {
            SessionHierarchy.INSTANCE.register("root", "child");
            SessionHierarchy.INSTANCE.register("child", "grandchild");
            assertThat(SessionHierarchy.INSTANCE.getDepth("grandchild")).isEqualTo(2);
        }

        @Test
        void deepNestingCalculatesCorrectDepth() {
            SessionHierarchy.INSTANCE.register("l0", "l1");
            SessionHierarchy.INSTANCE.register("l1", "l2");
            SessionHierarchy.INSTANCE.register("l2", "l3");
            SessionHierarchy.INSTANCE.register("l3", "l4");
            SessionHierarchy.INSTANCE.register("l4", "l5");

            assertThat(SessionHierarchy.INSTANCE.getDepth("l0")).isEqualTo(0);
            assertThat(SessionHierarchy.INSTANCE.getDepth("l1")).isEqualTo(1);
            assertThat(SessionHierarchy.INSTANCE.getDepth("l2")).isEqualTo(2);
            assertThat(SessionHierarchy.INSTANCE.getDepth("l3")).isEqualTo(3);
            assertThat(SessionHierarchy.INSTANCE.getDepth("l4")).isEqualTo(4);
            assertThat(SessionHierarchy.INSTANCE.getDepth("l5")).isEqualTo(5);
        }

        @Test
        void depthUpdatesAfterUnregister() {
            SessionHierarchy.INSTANCE.register("root", "child");
            SessionHierarchy.INSTANCE.register("child", "grandchild");

            assertThat(SessionHierarchy.INSTANCE.getDepth("grandchild")).isEqualTo(2);

            // 注销 child 后，grandchild 变成无父会话
            SessionHierarchy.INSTANCE.unregister("child");
            assertThat(SessionHierarchy.INSTANCE.getDepth("grandchild")).isEqualTo(0);
        }
    }

    @Nested
    class ConcurrentSafety {

        @Test
        void concurrentRegistersDoNotLoseData() throws Exception {
            int threadCount = 20;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int i = 0; i < threadCount; i++) {
                final int idx = i;
                executor.submit(() -> {
                    try {
                        SessionHierarchy.INSTANCE.register("parent", "child-" + idx);
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(5, TimeUnit.SECONDS);
            executor.shutdown();

            Set<String> children = SessionHierarchy.INSTANCE.getChildren("parent");
            assertThat(children).hasSize(threadCount);
        }

        @Test
        void concurrentRegisterAndUnregister() throws Exception {
            // 先注册一批
            for (int i = 0; i < 50; i++) {
                SessionHierarchy.INSTANCE.register("parent", "child-" + i);
            }

            int threadCount = 20;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            // 并发注销前 20 个
            for (int i = 0; i < threadCount; i++) {
                final int idx = i;
                executor.submit(() -> {
                    try {
                        SessionHierarchy.INSTANCE.unregister("child-" + idx);
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(5, TimeUnit.SECONDS);
            executor.shutdown();

            Set<String> children = SessionHierarchy.INSTANCE.getChildren("parent");
            assertThat(children).hasSize(30); // 50 - 20 = 30
        }
    }

    @Nested
    class Clear {

        @Test
        void clearRemovesAllRelationships() {
            SessionHierarchy.INSTANCE.register("a", "b");
            SessionHierarchy.INSTANCE.register("b", "c");
            SessionHierarchy.INSTANCE.register("x", "y");

            SessionHierarchy.INSTANCE.clear();

            assertThat(SessionHierarchy.INSTANCE.getChildren("a")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getChildren("b")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getChildren("x")).isEmpty();
            assertThat(SessionHierarchy.INSTANCE.getParent("b")).isNull();
            assertThat(SessionHierarchy.INSTANCE.getParent("c")).isNull();
            assertThat(SessionHierarchy.INSTANCE.getDepth("c")).isEqualTo(0);
        }
    }
}
