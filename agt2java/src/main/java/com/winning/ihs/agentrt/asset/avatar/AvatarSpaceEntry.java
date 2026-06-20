package com.winning.ihs.agentrt.asset.avatar;

import java.nio.file.Path;

/** 分身目录扫描条目。 */
public class AvatarSpaceEntry {

    private final String avatarDir;
    private final Path configFile;
    private final boolean legacy;
    private final boolean manifest;

    public AvatarSpaceEntry(String avatarDir, Path configFile, boolean legacy, boolean manifest) {
        this.avatarDir = avatarDir;
        this.configFile = configFile;
        this.legacy = legacy;
        this.manifest = manifest;
    }

    public String avatarDir() { return avatarDir; }

    public Path configFile() { return configFile; }

    public boolean legacy() { return legacy; }

    public boolean manifest() { return manifest; }
}
