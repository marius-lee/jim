package org.jim.server.command.handler;

import com.alibaba.fastjson.JSONObject;
import org.jim.core.ImChannelContext;
import org.jim.core.ImPacket;
import org.jim.core.config.ImConfig;
import org.jim.core.exception.ImException;
import org.jim.core.packets.ChatBody;
import org.jim.core.packets.ChatType;
import org.jim.core.packets.Command;
import org.jim.core.packets.RespBody;
import org.jim.server.ImServerChannelContext;
import org.jim.server.JimServerAPI;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.command.AbstractCmdHandler;
import org.jim.server.config.ImServerConfig;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.config.ReliableConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.reliable.ReliableSequence;
import org.jim.server.protocol.ProtocolManager;
import org.jim.server.queue.MsgQueueRunnable;
import org.jim.server.util.ChatKit;
import java.util.Objects;

/**
 * 版本: [1.0]
 * 功能说明: 聊天请求cmd消息命令处理器
 * @author : WChao 创建时间: 2017年9月22日 下午2:58:59
 */
public class ChatReqHandler extends AbstractCmdHandler {

	@Override
	public ImPacket handler(ImPacket packet, ImChannelContext channelContext) throws ImException {
		ImServerChannelContext imServerChannelContext = (ImServerChannelContext)channelContext;
		if (packet.getBody() == null) {
			throw new ImException("body is null");
		}
		ChatBody chatBody = ChatKit.toChatBody(packet.getBody(), channelContext);
		//聊天数据格式不正确：先判空再序列化，避免空指针
		if(chatBody == null || chatBody.getChatType() == null || ChatType.forNumber(chatBody.getChatType()) == null){
			MetricsRegistry.inc("chat.invalid");
			return ProtocolManager.Packet.dataInCorrect(channelContext);
		}
		ImServerConfig imServerConfig = ImConfig.Global.get();
		ReliableConfig reliableConfig = imServerConfig == null ? null : imServerConfig.getReliableConfig();
		PersistenceConfig persistenceConfig = imServerConfig == null ? null : imServerConfig.getPersistenceConfig();
		boolean reliableRetry = reliableConfig != null && reliableConfig.isEnabled()
				&& reliableConfig.isRetryEnabled() && persistenceConfig != null
				&& persistenceConfig.getMessageStore() != null;
		Long reliableSeq = null;
		if(reliableRetry && ChatType.CHAT_TYPE_PRIVATE.getNumber() == chatBody.getChatType()){
			JSONObject extras = chatBody.getExtras() == null ? new JSONObject() : chatBody.getExtras();
			reliableSeq = ReliableSequence.next();
			extras.put("seq", reliableSeq);
			chatBody.setExtras(extras);
		}
		packet.setBody(chatBody.toByte());
		//异步调用业务处理消息接口
		MsgQueueRunnable msgQueueRunnable = getMsgQueueRunnable(imServerChannelContext);
		if(msgQueueRunnable == null){
			MetricsRegistry.inc("chat.queue.missing");
			return ProtocolManager.Packet.dataInCorrect(channelContext);
		}
		msgQueueRunnable.addMsg(chatBody);
		msgQueueRunnable.executor.execute(msgQueueRunnable);
		MetricsRegistry.inc("chat.received");
		ImPacket chatPacket = new ImPacket(Command.COMMAND_CHAT_REQ,new RespBody(Command.COMMAND_CHAT_REQ,chatBody).toByte());
		//设置同步序列号;
		chatPacket.setSynSeq(packet.getSynSeq());
		boolean isStore = imServerConfig != null && ImServerConfig.ON.equals(imServerConfig.getIsStore());
		boolean gateway = ScaleOut.isGatewayActive();
		//私聊
		if(ChatType.CHAT_TYPE_PRIVATE.getNumber() == chatBody.getChatType()){
			String toId = chatBody.getTo();
			//网关节点不持有业务连接：由异步处理器经总线转发，本地不再判断在线状态。
			if(gateway){
				MetricsRegistry.inc("chat.gateway.forwarded");
				return ProtocolManager.Packet.success(channelContext);
			}
			if(ChatKit.isOnline(toId, isStore)){
				JimServerAPI.sendToUser(toId, chatPacket);
				if(reliableRetry && reliableSeq != null && reliableConfig.getPendingAckRegistry() != null){
					reliableConfig.getPendingAckRegistry().register(
							toId, chatBody.getId(), reliableSeq,
							org.jim.server.reliable.PendingAckRegistry.TYPE_LIVE,
							chatBody, reliableConfig.getRetryIntervalMs(),
							reliableConfig.getRetryMaxAttempts(), reliableConfig.getAckWindowSeconds() * 1000L);
					MetricsRegistry.inc("reliable.live.awaitAck");
				}
				MetricsRegistry.inc("chat.success");
				//发送成功响应包
				return ProtocolManager.Packet.success(channelContext);
			}else{
				MetricsRegistry.inc("chat.offline");
				//用户不在线响应包
				return ProtocolManager.Packet.offline(channelContext);
			}
		//群聊
		}else if(ChatType.CHAT_TYPE_PUBLIC.getNumber() == chatBody.getChatType()){
			String groupId = chatBody.getGroupId();
			if(gateway){
				MetricsRegistry.inc("chat.gateway.forwarded");
				return ProtocolManager.Packet.success(channelContext);
			}
			JimServerAPI.sendToGroup(groupId, chatPacket);
			MetricsRegistry.inc("chat.group");
			//发送成功响应包
			return ProtocolManager.Packet.success(channelContext);
		}
		return null;
	}

	@Override
	public Command command() {
		return Command.COMMAND_CHAT_REQ;
	}

	/**
	 * 获取聊天业务处理异步消息队列
	 * @param imServerChannelContext IM通道上下文
	 * @return
	 */
	private MsgQueueRunnable getMsgQueueRunnable(ImServerChannelContext imServerChannelContext){
		MsgQueueRunnable msgQueueRunnable = (MsgQueueRunnable)imServerChannelContext.getMsgQue();
		if(msgQueueRunnable == null){
			return null;
		}
		if(Objects.nonNull(msgQueueRunnable.getProtocolCmdProcessor())){
			return msgQueueRunnable;
		}
		synchronized (MsgQueueRunnable.class){
			msgQueueRunnable.setProtocolCmdProcessor(this.getSingleProcessor());
		}
		return msgQueueRunnable;
	}

}
