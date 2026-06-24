package com.winning.ihs.agentrt.asset.avatar;

import java.nio.file.Path;

/** 分身目录扫描条目。 */
public class AvatarSpaceEntry {

    private final String avatarDir;
    private final Path configFile;

    public AvatarSpaceEntry(String avatarDir, Path configFile) {
        this.avatarDir = avatarDir;
        this.configFile = configFile;
    }

    public String avatarDir() {
        return avatarDir;
    }

    public Path configFile() {
        return configFile;
    }
}
