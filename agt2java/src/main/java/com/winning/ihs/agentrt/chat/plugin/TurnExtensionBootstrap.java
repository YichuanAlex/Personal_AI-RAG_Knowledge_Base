package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.chat.extend.DbMetadataTurnExtension;
import com.winning.ihs.agentrt.chat.extend.GroupTurnExtension;
import com.winning.ihs.agentrt.chat.extend.PlanTurnExtension;
import com.winning.ihs.agentrt.chat.extend.TodoTurnExtension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 启动时注册内置 Turn 扩展 */
public final class TurnExtensionBootstrap {

    private static final Logger log = LoggerFactory.getLogger(TurnExtensionBootstrap.class);
    private static volatile boolean initialized;

    private TurnExtensionBootstrap() {}

    public static void init() {
        if (initialized) {
            return;
        }
        synchronized (TurnExtensionBootstrap.class) {
            if (initialized) {
                return;
            }
            TurnExtensionRegistry.register(new DbMetadataTurnExtension());
            TurnExtensionRegistry.register(new GroupTurnExtension());
            TurnExtensionRegistry.register(new PlanTurnExtension());
            TurnExtensionRegistry.register(new TodoTurnExtension());
            initialized = true;
            log.info("Turn extensions initialized: {}", TurnExtensionRegistry.extensions().stream()
                    .map(TurnExtension::id).toList());
        }
    }
}
