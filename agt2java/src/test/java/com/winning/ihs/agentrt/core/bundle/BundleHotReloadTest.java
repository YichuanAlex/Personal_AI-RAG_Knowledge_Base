package com.winning.ihs.agentrt.core.bundle;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BundleHotReloadTest {

    @Test
    void checksumCalculationWorks() throws Exception {
        Path dir = Files.createTempDirectory("bundle-test");
        Path file = dir.resolve("test.md");
        Files.writeString(file, "hello world");

        String checksum = BundleHotReloadUtils.calculateChecksum(file.toString());
        assertFalse(checksum.isEmpty(), "checksum should not be empty for existing file");
        assertEquals(64, checksum.length(), "SHA-256 hex string should be 64 chars");

        Files.deleteIfExists(file);
        Files.deleteIfExists(dir);
    }

    @Test
    void checksumForNonexistentFileIsEmpty() {
        String checksum = BundleHotReloadUtils.calculateChecksum("/nonexistent/path");
        assertTrue(checksum.isEmpty(), "checksum should be empty for nonexistent file");
    }

    @Test
    void checksumForNullPathIsEmpty() {
        String checksum = BundleHotReloadUtils.calculateChecksum(null);
        assertTrue(checksum.isEmpty(), "checksum should be empty for null path");
    }

    @Test
    void hasChangedDetectsModification() throws Exception {
        Path dir = Files.createTempDirectory("bundle-test");
        Path file = dir.resolve("change.md");
        Files.writeString(file, "original content");

        String originalChecksum = BundleHotReloadUtils.calculateChecksum(file.toString());

        assertFalse(BundleHotReloadUtils.hasChanged(file.toString(), originalChecksum));

        Files.writeString(file, "modified content");
        assertTrue(BundleHotReloadUtils.hasChanged(file.toString(), originalChecksum));

        Files.deleteIfExists(file);
        Files.deleteIfExists(dir);
    }

    @Test
    void hasChangedReturnsFalseForNullInputs() {
        assertFalse(BundleHotReloadUtils.hasChanged(null, "abc"));
        assertFalse(BundleHotReloadUtils.hasChanged("/some/path", null));
    }

    @Test
    void bundleChecksumFieldWorks() {
        Bundle bundle = new Bundle();
        bundle.setChecksum("abc123");
        assertEquals("abc123", bundle.getChecksum());
    }

    @Test
    void bundleBuilderIncludesChecksum() {
        Bundle bundle = Bundle.builder()
                .id("test")
                .path("/tmp/test")
                .checksum("sha256hash")
                .build();
        assertEquals("sha256hash", bundle.getChecksum());
    }

    @Test
    void bundleLifecycleWorks() throws Exception {
        Path bundlePath = Files.createTempDirectory("bundle-lifecycle");

        Bundle bundle = new Bundle();
        bundle.setId("test-bundle");
        bundle.setPath(bundlePath.toString());

        assertTrue(bundle.load());
        assertTrue(bundle.isLoaded());
        assertTrue(bundle.isEnabled());

        bundle.unload();
        assertFalse(bundle.isLoaded());
        assertFalse(bundle.isEnabled());

        Files.deleteIfExists(bundlePath);
    }

    @Test
    void bundleLoaderFindBundleIdByPath() throws Exception {
        Path bundleDir = Files.createTempDirectory("bundle-find");

        BundleLoader loader = new BundleLoader();
        Bundle bundle = new Bundle();
        bundle.setId("x");
        bundle.setPath(bundleDir.toString());
        bundle.setChecksum("fake");
        bundle.setLoaded(true);
        bundle.setEnabled(true);
        loader.getLoadedBundles().put("x", bundle);

        String foundId = loader.findBundleIdByPath(bundleDir.toString());
        assertEquals("x", foundId);

        Files.deleteIfExists(bundleDir);
    }

    @Test
    void checksumWorksForDirectory() throws Exception {
        Path dir = Files.createTempDirectory("bundle-dir-test");
        Files.writeString(dir.resolve("SKILL.md"), "---\nname: test\n---\ncontent");
        Files.writeString(dir.resolve("extra.md"), "extra content");

        String checksum = BundleHotReloadUtils.calculateChecksum(dir.toString());
        assertFalse(checksum.isEmpty(), "directory checksum should not be empty");
        assertEquals(64, checksum.length(), "SHA-256 hex should be 64 chars");

        Files.deleteIfExists(dir.resolve("SKILL.md"));
        Files.deleteIfExists(dir.resolve("extra.md"));
        Files.deleteIfExists(dir);
    }

    @Test
    void directoryChecksumChangesWhenFileModified() throws Exception {
        Path dir = Files.createTempDirectory("bundle-change-test");
        Files.writeString(dir.resolve("SKILL.md"), "original");

        String original = BundleHotReloadUtils.calculateChecksum(dir.toString());

        // No change
        assertFalse(BundleHotReloadUtils.hasChanged(dir.toString(), original));

        // Modify file
        Files.writeString(dir.resolve("SKILL.md"), "modified");
        assertTrue(BundleHotReloadUtils.hasChanged(dir.toString(), original));

        Files.deleteIfExists(dir.resolve("SKILL.md"));
        Files.deleteIfExists(dir);
    }

    @Test
    void bundleLoaderReloadBundleNoChange() throws Exception {
        Path bundleDir = Files.createTempDirectory("bundle-reload");
        Files.writeString(bundleDir.resolve("SKILL.md"), "---\nname: test\n---\ncontent");

        BundleLoader loader = new BundleLoader();
        Bundle bundle = new Bundle();
        bundle.setId("unchanged");
        bundle.setPath(bundleDir.toString());
        String checksum = BundleHotReloadUtils.calculateChecksum(bundleDir.toString());
        bundle.setChecksum(checksum);
        bundle.setLoaded(true);
        bundle.setEnabled(true);
        loader.getLoadedBundles().put("unchanged", bundle);

        boolean result = loader.reloadBundle("unchanged");
        assertFalse(result, "should skip reload when checksum unchanged");

        Files.deleteIfExists(bundleDir.resolve("SKILL.md"));
        Files.deleteIfExists(bundleDir);
    }
}