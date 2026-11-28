package org.jim.server.command.handler;

import org.apache.commons.collections4.CollectionUtils;
import org.jim.core.*;
import org.jim.core.config.ImConfig;
import org.jim.core.exception.ImException;
import org.jim.core.message.MessageHelper;
import org.jim.core.packets.*;
import org.jim.core.protocol.IProtocol;
import org.jim.core.utils.JsonKit;
import org.jim.server.ImServerChannelContext;
import org.jim.server.JimServerAPI;
import org.jim.server.command.AbstractCmdHandler;
import org.jim.server.command.CommandManager;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.processor.login.LoginCmdProcessor;
import org.jim.server.config.ImServerConfig;
import org.jim.server.protocol.ProtocolManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.List;
import java.util.Objects;

/**
 * 登录消息命令处理器
 * @author WChao
 * @date 2018年4月10日 下午2:40:07
 */
public class LoginReqHandler extends AbstractCmdHandler {

	private static Logger log = LoggerFactory.getLogger(LoginReqHandler.class);

	@Override
	public ImPacket handler(ImPacket packet, ImChannelContext imChannelContext) throws ImException {
		ImServerChannelContext imServerChannelContext = (ImServerChannelContext)imChannelContext;
		LoginReqBody loginReqBody = packet.getBody() == null
				? null : JsonKit.toBean(packet.getBody(), LoginReqBody.class);
		if(loginReqBody == null){
			MetricsRegistry.inc("login.failed");
			return ProtocolManager.Converter.respPacket(LoginRespBody.failed("invalid login body"), imChannelContext);
		}

		LoginCmdProcessor loginProcessor = this.getSingleProcessor(LoginCmdProcessor.class);
		LoginRespBody loginRespBody = loginProcessor == null
				? LoginRespBody.success() : loginProcessor.doLogin(loginReqBody, imChannelContext);

		if (Objects.isNull(loginRespBody) || Objects.isNull(loginRespBody.getCode())
				|| loginRespBody.getCode() != ImStatus.C10007.getCode()) {
			MetricsRegistry.inc("login.failed");
			if(loginProcessor != null){
				loginProcessor.onFailed(imChannelContext);
			}
			LoginRespBody failedBody = loginRespBody == null ? LoginRespBody.failed() : loginRespBody;
			JimServerAPI.bSend(imChannelContext, ProtocolManager.Converter.respPacket(failedBody, imChannelContext));
			JimServerAPI.remove(imChannelContext, "userId or token is incorrect");
			return null;
		}

		// 优先使用 doLogin 返回的 user（JWT 模式下 token/user 均在此返回），兼容旧 processor。
		User user = loginRespBody.getUser();
		if(user == null && loginProcessor != null){
			user = loginProcessor.getUser(loginReqBody, imChannelContext);
		}
		if(user == null){
			user = User.newBuilder().userId(loginReqBody.getUserId())
					.status(UserStatusType.ONLINE.getStatus()).build();
		}

		IProtocol protocol = imServerChannelContext.getProtocolHandler() == null
				? null : imServerChannelContext.getProtocolHandler().getProtocol();
		user.setTerminal(Objects.isNull(protocol) ? Protocol.UNKNOWN : protocol.name());
		JimServerAPI.bindUser(imServerChannelContext, user);
		//初始化绑定或者解绑群组;
		initGroup(imChannelContext, user);
		if(loginProcessor != null){
			loginProcessor.onSuccess(user, imChannelContext);
		}
		MetricsRegistry.inc("login.success");
		return ProtocolManager.Converter.respPacket(loginRespBody, imChannelContext);
	}

	/**
	 * 初始化绑定或者解绑群组;
	 */
	public void initGroup(ImChannelContext imChannelContext , User user)throws ImException{
		String userId = user.getUserId();
		List<Group> groups = user.getGroups();
		if(CollectionUtils.isEmpty(groups))return;
		ImServerConfig imServerConfig = ImConfig.Global.get();
		boolean isStore = ImServerConfig.ON.equals(imServerConfig.getIsStore());
		MessageHelper messageHelper = imServerConfig.getMessageHelper();
		List<String> groupIds = null;
		if(isStore){
			groupIds = messageHelper.getGroups(userId);
		}
		//绑定群组
		for(Group group : groups){
			if(isStore && CollectionUtils.isNotEmpty(groupIds)){
				groupIds.remove(group.getGroupId());
			}
			ImPacket groupPacket = new ImPacket(Command.COMMAND_JOIN_GROUP_REQ,JsonKit.toJsonBytes(group));
			try {
				JoinGroupReqHandler joinGroupReqHandler = CommandManager.getCommand(Command.COMMAND_JOIN_GROUP_REQ, JoinGroupReqHandler.class);
				joinGroupReqHandler.handler(groupPacket, imChannelContext);
			} catch (Exception e) {
				log.error(e.toString(),e);
			}
		}
		if(isStore && groupIds != null){
			for(String groupId : groupIds){
				messageHelper.getBindListener().onAfterGroupUnbind(imChannelContext, Group.newBuilder().groupId(groupId).build());
			}
		}
	}
	@Override
	public Command command() {
		return Command.COMMAND_LOGIN_REQ;
	}

}
