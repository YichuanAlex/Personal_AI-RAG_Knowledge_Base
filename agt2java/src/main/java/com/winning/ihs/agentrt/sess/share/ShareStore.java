package com.winning.ihs.agentrt.sess.share;

import com.winning.ihs.agentrt.base.model.Share;
import com.winning.ihs.agentrt.base.service.ShareService;

import java.util.List;

/**
 * Share storage — mirrors TS share/ShareStore.ts 1:1.
 * Java adaptation: delegates to ShareService (disk or DB).
 */
public class ShareStore {

    public Share get(String id) {
        return ShareService.INSTANCE.getShare(id);
    }

    public List<Share> getBySession(String sessionID) {
        return ShareService.INSTANCE.listBySession(sessionID);
    }

    public Share create(Share share) {
        Share created = ShareService.INSTANCE.create(
                share.getSessionId(),
                share.getUserId(),
                share.getMessageId(),
                share.getAllowContinueAsk());
        return created;
    }

    public void delete(String id) {
        ShareService.INSTANCE.deleteShare(id, null);
    }
}
