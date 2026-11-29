package org.jim.server.store;

import org.jim.core.packets.ChatBody;

import java.util.List;

/**
 * 可靠消息存储 SPI。
 *
 * save/enqueue 均需保证 msg_id 幂等；offlineMessages 读取后由调用方 confirmOffline。
 * 二期引入 ACK 后，confirm 时机将改为「收到客户端确认」而非「拉取即确认」。
 */
public interface ReliableMessageStore {

    /** 幂等写入消息主表；返回 true 表示本次确实新增。 */
    boolean save(ChatBody chatBody);

    boolean exists(String messageId);

    /** 幂等写入某用户的离线队列。 */
    boolean enqueue(String userId, ChatBody chatBody);

    /** peerId 与 groupId 至少有一个为空；两者均空表示取该用户全部离线消息。 */
    List<ChatBody> offlineMessages(String userId, String peerId, String groupId);

    void confirmOffline(String userId, String messageId);

    /**
     * 二期：标记离线消息已投递给客户端，等待 ACK。
     * 默认空实现，老实现无需改动即可继续运行。
     */
    default void markDelivered(String userId, String messageId) {
    }

    /**
     * 二期：记录客户端 ACK 已到达；由实现决定是否更新审计表。
     */
    default void markAcked(String userId, String messageId) {
    }

    /**
     * 二期：记录已读回执。
     */
    default void markRead(String userId, String messageId, Long readTime) {
    }

    /** 历史消息分页；beginTime/endTime 可为空，offset/count 可为空。 */
    List<ChatBody> historyMessages(String userId, String peerId, String groupId,
                                   Double beginTime, Double endTime, Integer offset, Integer count);
}
