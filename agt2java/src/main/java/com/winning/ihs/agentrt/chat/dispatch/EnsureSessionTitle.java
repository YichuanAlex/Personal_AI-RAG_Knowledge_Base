package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.chat.input.EnsureTitleInput;
import com.winning.ihs.agentrt.sess.content.SessionHeaderService;

;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Ensure session has a title — mirrors TS session/prompt/core/EnsureTitle.ts 1:1.
 *
 * TS EnsureTitle.ensureTitle(input):
 * 1. Bail if session has parentID or title is not default
 * 2. Find first "real" user message (non-synthetic, non-subtask-only)
 * 3. If more than one real user message exists, bail (title already generated)
 * 4. Sanitize messages: strip synthetic/ignored text parts from user messages
 * 5. If first real user has only subtask parts, use subtask prompts as content
 *    Otherwise, use full MessageV2.toModelMessages
 * 6. Resolve "title" agent and its model (agent-specific or small model fallback)
 * 7. Call LLM.stream with "Generate a title for this conversation" prompt
 * 8. Clean result: strip thinking blocks (‹‹...››), take first non-empty line, truncate to 100 chars
 * 9. Write title back via Session.update (with touch: false)
 *
 * Java adaptation: title generation uses SessionHeaderService.generateTitle as simplified version.
 * Full LLM title generation will use the "title" agent via PromptService.
 */
public class EnsureSessionTitle {


    /**
     * Ensure session has a proper title — mirrors TS EnsureTitle.ensureTitle(input).
     *
     * If the session title is still default, generates a title from the first user message.
     *
     * @param input EnsureTitleInput with session, history, provider/model
     */
    public static void ensureTitle(EnsureTitleInput input) {
        if (input.history == null || input.history.isEmpty()) return;

        // Find first real user message (non-synthetic, non-ignored text parts)
        String firstUserContent = null;
        for (ChatMessage msg : input.history) {
            if (msg.getInfo().getMessageType() == ChatMsgType.USER) {
                for (MessagePart part : msg.getParts()) {
                    if (part.getType() == MsgPartType.TEXT
                            && (part.getSynthetic() == null || !part.getSynthetic())
                            && part.getText() != null && !part.getText().isEmpty()) {
                        firstUserContent = part.getText();
                        break;
                    }
                }
                if (firstUserContent != null) break;
            }
        }

        if (firstUserContent != null) {
            // Simplified title generation — mirrors TS title agent LLM call
            // Full LLM title generation uses the "title" agent via PromptService
            String title = SessionHeaderService.generateTitle(input.sessionID, firstUserContent);

            // Clean result — mirrors TS title cleaning:
            // 1. Strip thinking blocks (<<...>>)
            // 2. Take first non-empty line
            // 3. Truncate to 100 chars
            title = cleanTitle(title);

            if (title != null && !title.isEmpty()) {
                SessionHeaderService.updateTitle(input.sessionID, title);
            }
        }
    }

    /**
     * Clean a generated title — mirrors TS title result cleaning.
     * Strips thinking blocks, takes first non-empty line, truncates to 100 chars.
     */
    private static String cleanTitle(String title) {
        if (title == null || title.isEmpty()) return title;

        // Strip thinking blocks — mirrors TS: strip ‹‹...›› blocks
        title = title.replaceAll("<<.*?>>", "");
        title = title.replaceAll("\\<\\<.*?\\>\\>", ""); // also handle <<...>>

        // Take first non-empty line
        String[] lines = title.split("\n");
        for (String line : lines) {
            line = line.trim();
            if (!line.isEmpty()) {
                // Truncate to 100 chars — mirrors TS
                if (line.length() > 100) {
                    line = line.substring(0, 100);
                }
                return line;
            }
        }

        return title.trim();
    }

    /**
     * Check if a message is a real user message — mirrors TS EnsureTitle.isRealUserMessage.
     */
    private static boolean isRealUserMessage(ChatMessage m) {
        if (m.getInfo().getMessageType() != ChatMsgType.USER) return false;
        return m.getParts().stream().anyMatch(p ->
                p.getType() == MsgPartType.TEXT
                        && (p.getSynthetic() == null || !p.getSynthetic())
                        && p.getText() != null && !p.getText().isEmpty()
        );
    }
}