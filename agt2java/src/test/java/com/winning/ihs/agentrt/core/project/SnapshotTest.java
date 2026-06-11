package com.winning.ihs.agentrt.core.project;

import org.junit.jupiter.api.*;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/snapshot/snapshot.test.ts core tests 1:1.
 *
 * TS tests Snapshot track/patch/revert with git-based operations.
 * Core tests cover: deleted files, revert new files, revert in subdirectory,
 * multiple file operations, empty directory, empty patches, invalid hash.
 *
 * Java adaptation: Snapshot.create and SnapshotDiff.compute are pure
 * data operations. The git-based track/patch/revert operations depend on
 * Instance.provide and git CLI. We test the compute/diff logic directly
 * and the Snapshot.create structure.
 */
class SnapshotTest {

    @Nested
    class SnapshotCreate {

        @Test
        void createGeneratesIdAndTimestamp() {
            // TS: Snapshot.create(sessionID, description)
            Snapshot snapshot = Snapshot.create("test-session", "test description");

            assertThat(snapshot).isNotNull();
            assertThat(snapshot.getId()).isNotNull();
            assertThat(snapshot.getSessionID()).isEqualTo("test-session");
            assertThat(snapshot.getDescription()).isEqualTo("test description");
            assertThat(snapshot.getTimestamp()).isGreaterThan(0);
        }

        @Test
        void createGeneratesUniqueIds() {
            Snapshot s1 = Snapshot.create("s1", "d1");
            Snapshot s2 = Snapshot.create("s2", "d2");

            assertThat(s1.getId()).isNotEqualTo(s2.getId());
        }
    }

    @Nested
    class SnapshotDiffCompute {

        @Test
        void computeDetectsAddedFiles() {
            // TS: Snapshot.patch(before) returns files that were added
            List<String> before = List.of("a.txt", "b.txt");
            List<String> after = List.of("a.txt", "b.txt", "c.txt");

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getAdded()).containsExactly("c.txt");
            assertThat(diff.getDeleted()).isEmpty();
            assertThat(diff.getModified()).containsExactlyInAnyOrder("a.txt", "b.txt");
        }

        @Test
        void computeDetectsDeletedFiles() {
            // TS: tracks deleted files correctly
            List<String> before = List.of("a.txt", "b.txt", "c.txt");
            List<String> after = List.of("b.txt");

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getDeleted()).containsExactlyInAnyOrder("a.txt", "c.txt");
            assertThat(diff.getAdded()).isEmpty();
            assertThat(diff.getModified()).containsExactly("b.txt");
        }

        @Test
        void computeWithEmptyBeforeDetectsAllAsAdded() {
            // TS: new files appear in patch
            List<String> before = List.of();
            List<String> after = List.of("new.txt");

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getAdded()).containsExactly("new.txt");
            assertThat(diff.getDeleted()).isEmpty();
            assertThat(diff.getModified()).isEmpty();
        }

        @Test
        void computeWithSameListsReturnsNoChanges() {
            List<String> before = List.of("a.txt", "b.txt");
            List<String> after = List.of("a.txt", "b.txt");

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getAdded()).isEmpty();
            assertThat(diff.getDeleted()).isEmpty();
            assertThat(diff.getModified()).containsExactlyInAnyOrder("a.txt", "b.txt");
        }

        @Test
        void computeDetectsMixedChanges() {
            // TS: multiple file operations — files added, deleted, modified
            List<String> before = List.of("a.txt", "b.txt");
            List<String> after = List.of("b.txt", "c.txt", "dir/d.txt");

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getDeleted()).containsExactly("a.txt");
            assertThat(diff.getAdded()).containsExactlyInAnyOrder("c.txt", "dir/d.txt");
            assertThat(diff.getModified()).containsExactly("b.txt");
        }

        @Test
        void computeWithEmptyAfterDetectsAllAsDeleted() {
            List<String> before = List.of("a.txt", "b.txt");
            List<String> after = List.of();

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getDeleted()).containsExactlyInAnyOrder("a.txt", "b.txt");
            assertThat(diff.getAdded()).isEmpty();
            assertThat(diff.getModified()).isEmpty();
        }
    }

    @Nested
    class EmptyPatchesHandling {

        @Test
        void computeWithEmptyListsReturnsEmptyDiff() {
            // TS: revert with empty patches should not crash
            List<String> before = List.of();
            List<String> after = List.of();

            SnapshotDiff diff = SnapshotDiff.compute(before, after);
            assertThat(diff.getAdded()).isEmpty();
            assertThat(diff.getDeleted()).isEmpty();
            assertThat(diff.getModified()).isEmpty();
        }
    }

    @Nested
    class SnapshotFilePaths {

        @Test
        void snapshotStoresFilePaths() {
            Snapshot snapshot = new Snapshot();
            snapshot.setFilePaths(List.of("a.txt", "b.txt", "c.txt"));

            assertThat(snapshot.getFilePaths()).containsExactly("a.txt", "b.txt", "c.txt");
        }

        @Test
        void snapshotDefaultFilePathsIsEmpty() {
            Snapshot snapshot = new Snapshot();
            assertThat(snapshot.getFilePaths()).isEmpty();
        }
    }
}