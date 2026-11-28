package org.jim.server.processor.chat;

import org.jim.core.ImChannelContext;
import org.jim.core.config.ImConfig;
import org.jim.core.message.MessageHelper;
import org.jim.core.packets.ChatBody;
import org.jim.core.packets.ChatType;
import org.jim.core.packets.Message;
import org.jim.server.config.ImServerConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.store.ReliableMessageStore;
import org.jim.server.util.ChatKit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 可靠聊天异步处理器：MySQL 落库 + 幂等 + 离线写扩散。
 *
 * 覆盖 BaseAsyncChatMessageProcessor.process，避免 JDBC 开启时重复写 Redis timeline。
 * 仅在 jim.store.jdbc.enabled=true 时由 JimServer 注入。
 */
public class JdbcReliableChatProcessor extends BaseAsyncChatMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(JdbcReliableChatProcessor.class);

    private final ReliableMessageStore messageStore;
    private final ImServerConfig imServerConfig;

    public JdbcReliableChatProcessor(ReliableMessageStore messageStore) {
        if (messageStore == null) {
            throw new IllegalArgumentException("messageStore must not be null");
        }
        this.messageStore = messageStore;
        this.imServerConfig = ImConfig.Global.get();
    }

    @Override
    public void process(ImChannelContext imChannelContext, Message message) {
        if (!(message instanceof ChatBody)) {
            return;
        }
        ChatBody chatBody = (ChatBody) message;

        boolean inserted = messageStore.save(chatBody);
        MetricsRegistry.inc(inserted ? "message.persist.new" : "message.persist.duplicate");

        boolean isStore = ImServerConfig.ON.equals(imServerConfig.getIsStore());
        if (isStore) {
            if (ChatType.CHAT_TYPE_PRIVATE.getNumber() == integerValue(chatBody.getChatType())) {
                String to = chatBody.getTo();
                if (to != null && !ChatKit.isOnline(to, true)) {
                    messageStore.enqueue(to, chatBody);
                    MetricsRegistry.inc("message.offline.enqueue");
                }
            } else if (ChatType.CHAT_TYPE_PUBLIC.getNumber() == integerValue(chatBody.getChatType())) {
                String groupId = chatBody.getGroupId();
                MessageHelper messageHelper = imServerConfig.getMessageHelper();
                List<String> userIds = messageHelper == null ? null : messageHelper.getGroupUsers(groupId);
                boolean cluster = ImServerConfig.ON.equals(imServerConfig.getIsCluster());
                if (userIds != null) {
                    for (String userId : userIds) {
                        if (userId == null) {
                            continue;
                        }
                        boolean online = (cluster && messageHelper != null)
                                ? messageHelper.isOnline(userId) : ChatKit.isOnline(userId, true);
                        if (!online) {
                            messageStore.enqueue(userId, chatBody);
                            MetricsRegistry.inc("message.offline.enqueue");
                        }
                    }
                }
            }
        }
        doProcess(chatBody, imChannelContext);
    }

    @Override
    protected void doProcess(ChatBody chatBody, ImChannelContext imChannelContext) {
        MetricsRegistry.inc("message.process");
        if (log.isDebugEnabled()) {
            log.debug("message processed, msgId={}", chatBody.getId());
        }
    }

    private static int integerValue(Integer value) {
        return value == null ? -1 : value;
    }
}
