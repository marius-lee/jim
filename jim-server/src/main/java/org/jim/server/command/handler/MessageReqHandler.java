package org.jim.server.command.handler;

import com.alibaba.fastjson.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.jim.core.ImChannelContext;
import org.jim.core.ImPacket;
import org.jim.core.ImStatus;
import org.jim.core.config.ImConfig;
import org.jim.core.exception.ImException;
import org.jim.core.message.MessageHelper;
import org.jim.core.packets.ChatBody;
import org.jim.core.packets.Command;
import org.jim.core.packets.MessageReqBody;
import org.jim.core.packets.RespBody;
import org.jim.core.packets.UserMessageData;
import org.jim.core.utils.JsonKit;
import org.jim.server.command.AbstractCmdHandler;
import org.jim.server.config.ImServerConfig;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.config.ReliableConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.reliable.ReliableSequence;
import org.jim.server.protocol.ProtocolManager;
import org.jim.server.store.ReliableMessageStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 获取聊天消息命令处理器。
 *
 * JDBC 开启时走 ReliableMessageStore（MySQL 可信源），否则保持原有 Redis 路径。
 * 两条规定：请求体/type 必须判空；分页参数在存储层强制上限。
 *
 * @author WChao
 * @date 2018年4月10日 下午2:40:07
 */
public class MessageReqHandler extends AbstractCmdHandler {

    private static final Logger log = LoggerFactory.getLogger(MessageReqHandler.class);

    @Override
    public Command command() {
        return Command.COMMAND_GET_MESSAGE_REQ;
    }

    @Override
    public ImPacket handler(ImPacket packet, ImChannelContext imChannelContext) throws ImException {
        if (packet == null || packet.getBody() == null) {
            return getMessageFailedPacket(imChannelContext);
        }
        MessageReqBody messageReqBody;
        try {
            messageReqBody = JsonKit.toBean(packet.getBody(), MessageReqBody.class);
        } catch (Exception e) {
            return getMessageFailedPacket(imChannelContext);
        }
        if (messageReqBody == null) {
            return getMessageFailedPacket(imChannelContext);
        }

        //群组ID;
        String groupId = messageReqBody.getGroupId();
        //当前用户ID;
        String userId = messageReqBody.getUserId();
        //消息来源用户ID;
        String fromUserId = messageReqBody.getFromUserId();
        //消息区间开始时间;
        Double beginTime = messageReqBody.getBeginTime();
        //消息区间结束时间;
        Double endTime = messageReqBody.getEndTime();
        //分页偏移量;
        Integer offset = messageReqBody.getOffset();
        //分页数量;
        Integer count = messageReqBody.getCount();
        //消息类型：0=离线，1=历史；null 不再直接拆箱;
        Integer type = messageReqBody.getType();

        if (StringUtils.isEmpty(userId) || type == null || (0 != type && 1 != type)) {
            MetricsRegistry.inc("message.query.invalid");
            return getMessageFailedPacket(imChannelContext);
        }

        ImServerConfig imServerConfig = ImConfig.Global.get();
        PersistenceConfig persistenceConfig = imServerConfig == null ? null : imServerConfig.getPersistenceConfig();
        ReliableConfig reliableConfig = imServerConfig == null ? null : imServerConfig.getReliableConfig();
        if (persistenceConfig != null && persistenceConfig.isJdbcEnabled()
                && persistenceConfig.getMessageStore() != null) {
            return handleJdbc(persistenceConfig.getMessageStore(), imChannelContext,
                    userId, fromUserId, groupId, beginTime, endTime, offset, count, type, reliableConfig);
        }

        //兼容路径：沿用原 Redis MessageHelper;
        if (imServerConfig == null || !ImServerConfig.ON.equals(imServerConfig.getIsStore())) {
            return getMessageFailedPacket(imChannelContext);
        }
        MessageHelper messageHelper = imServerConfig.getMessageHelper();
        if (messageHelper == null) {
            return getMessageFailedPacket(imChannelContext);
        }
        UserMessageData messageData = null;
        int typeValue = type.intValue();
        if (!StringUtils.isEmpty(groupId)) {
            if (0 == typeValue) {
                messageData = messageHelper.getGroupOfflineMessage(userId, groupId);
            } else {
                messageData = messageHelper.getGroupHistoryMessage(userId, groupId, beginTime, endTime, offset, count);
            }
        } else if (StringUtils.isEmpty(fromUserId)) {
            if (0 == typeValue) {
                messageData = messageHelper.getFriendsOfflineMessage(userId);
            } else {
                return getMessageFailedPacket(imChannelContext);
            }
        } else {
            if (0 == typeValue) {
                messageData = messageHelper.getFriendsOfflineMessage(userId, fromUserId);
            } else {
                messageData = messageHelper.getFriendHistoryMessage(userId, fromUserId, beginTime, endTime, offset, count);
            }
        }
        RespBody resPacket = new RespBody(Command.COMMAND_GET_MESSAGE_RESP,
                0 == typeValue ? ImStatus.C10016 : ImStatus.C10018);
        resPacket.setData(messageData);
        return ProtocolManager.Converter.respPacket(resPacket, imChannelContext);
    }

    /** MySQL 可信源查询；二期开启严格 ACK 后改为 ACK 到达才删除离线记录。 */
    private ImPacket handleJdbc(ReliableMessageStore store, ImChannelContext imChannelContext,
                                String userId, String fromUserId, String groupId,
                                Double beginTime, Double endTime, Integer offset, Integer count,
                                Integer type, ReliableConfig reliableConfig) throws ImException {
        try {
            List<ChatBody> messages = (0 == type)
                    ? store.offlineMessages(userId, fromUserId, groupId)
                    : store.historyMessages(userId, fromUserId, groupId, beginTime, endTime, offset, count);

            UserMessageData messageData = new UserMessageData(userId);
            for (ChatBody message : messages) {
                if (message == null) {
                    continue;
                }
                if (StringUtils.isNotEmpty(message.getGroupId())) {
                    append(messageData.getGroups(), message.getGroupId(), message);
                } else {
                    String peer = userId.equals(message.getFrom()) ? message.getTo() : message.getFrom();
                    append(messageData.getFriends(), StringUtils.isEmpty(peer) ? fromUserId : peer, message);
                }
                if (0 == type && message.getId() != null) {
                    if (reliableConfig != null && reliableConfig.isEnabled()
                            && reliableConfig.isOfflineAckDeleteEnabled()) {
                        awaitOfflineAck(store, reliableConfig, userId, message);
                    } else {
                        try {
                            store.confirmOffline(userId, message.getId());
                        } catch (Exception e) {
                            // 一期语义：确认失败不影响本次读取结果，待下次拉取重试。
                            log.warn("confirm offline message failed, userId={}, msgId={}",
                                    userId, message.getId(), e);
                        }
                    }
                }
            }
            MetricsRegistry.inc(0 == type ? "message.query.offline.jdbc" : "message.query.history.jdbc");
            RespBody resPacket = new RespBody(Command.COMMAND_GET_MESSAGE_RESP,
                    0 == type ? ImStatus.C10016 : ImStatus.C10018);
            resPacket.setData(messageData);
            return ProtocolManager.Converter.respPacket(resPacket, imChannelContext);
        } catch (Exception e) {
            log.error("query messages from MySQL failed, userId={}", userId, e);
            MetricsRegistry.inc("message.query.failed");
            return getMessageFailedPacket(imChannelContext);
        }
    }

    /**
     * 二期语义：离线消息只标记为已投递，不删除；等客户端 cmd=21 ACK 到达再删除。
     */
    private void awaitOfflineAck(ReliableMessageStore store, ReliableConfig reliableConfig,
                                 String userId, ChatBody message) {
        long seq = ReliableSequence.next();
        JSONObject extras = message.getExtras() == null ? new JSONObject() : message.getExtras();
        extras.put("seq", seq);
        message.setExtras(extras);

        try {
            store.markDelivered(userId, message.getId());
        } catch (Exception e) {
            log.warn("mark offline delivered failed, userId={}, msgId={}", userId, message.getId(), e);
        }
        if (reliableConfig.getPendingAckRegistry() != null) {
            reliableConfig.getPendingAckRegistry().register(
                    userId, message.getId(), seq,
                    org.jim.server.reliable.PendingAckRegistry.TYPE_OFFLINE,
                    null, reliableConfig.getRetryIntervalMs(),
                    reliableConfig.getRetryMaxAttempts(), reliableConfig.getAckWindowSeconds() * 1000L);
        }
        MetricsRegistry.inc("reliable.offline.awaitAck");
    }

    private static void append(Map<String, List<ChatBody>> map, String key, ChatBody message) {
        String safeKey = StringUtils.isEmpty(key) ? "" : key;
        List<ChatBody> list = map.get(safeKey);
        if (list == null) {
            list = new ArrayList<ChatBody>();
            map.put(safeKey, list);
        }
        list.add(message);
    }

    /**
     * 获取用户消息失败响应包;
     * @param imChannelContext
     * @return
     */
    public ImPacket getMessageFailedPacket(ImChannelContext imChannelContext) throws ImException{
        RespBody resPacket = new RespBody(Command.COMMAND_GET_MESSAGE_RESP,ImStatus.C10015);
        return ProtocolManager.Converter.respPacket(resPacket, imChannelContext);
    }
}
