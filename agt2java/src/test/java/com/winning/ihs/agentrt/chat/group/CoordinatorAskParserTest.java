package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupSeatRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CoordinatorAskParserTest {

    @Test
    void extractLineMentioningMemberId() {
        String text = """
                开题完毕。
                请 emolin 针对 CPO 与半导体分歧先做八维扫描。
                下一席 fundfl 再验资金。
                """;
        GroupMember emolin = member("emolin", "情绪周期与主线分析师");

        String line = CoordinatorAskParser.extractLineMentioningMember(text, "emolin", emolin);

        assertThat(line).contains("emolin");
        assertThat(line).contains("八维");
    }

    @Test
    void extractLastSubstantiveParagraphSkipsTable() {
        String text = """
                | 主线 | 判定 |
                | CPO | A+ |

                综上 PCB 主线被否决，请资金席验证 CPO 与半导体孰强。
                """;

        String para = CoordinatorAskParser.extractLastSubstantiveParagraph(text);

        assertThat(para).contains("PCB");
        assertThat(para).doesNotStartWith("|");
    }

    private static GroupMember member(String id, String role) {
        GroupMember m = new GroupMember();
        m.setId(id);
        m.setRole(role);
        m.setKind(GroupSeatRef.Kind.AVATAR);
        return m;
    }
}
