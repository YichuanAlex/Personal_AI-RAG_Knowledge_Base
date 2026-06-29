package com.winning.ihs.agentic.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** WinCode 技能本地安装（仅落盘 dgspace，不写库、不同步 Git）。 */
@Data
@ConfigurationProperties(prefix = "agentic.wincode")
public class WincodeLocalProperties {

    /** TFS Personal Access Token，用于 clone WinCode 技能 Git 仓库。 */
    private String tfsPat = "";

    public boolean hasPat() {
        if (tfsPat == null || tfsPat.isBlank()) {
            return false;
        }
        String trimmed = tfsPat.trim();
        return trimmed.length() >= 20;
    }
}
