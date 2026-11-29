/**
 * 
 */
package org.jim.server;

import com.google.common.base.Stopwatch;
import org.jim.core.ImConst;
import org.jim.core.cache.redis.RedissonTemplate;
import org.jim.core.packets.Command;
import org.jim.server.cluster.redis.RedisCluster;
import org.jim.server.cluster.redis.RedisClusterConfig;
import org.jim.server.command.CommandManager;
import org.jim.server.command.handler.ChatReqHandler;
import org.jim.server.command.handler.LoginReqHandler;
import org.jim.server.config.ImServerConfig;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.config.ReliableConfig;
import org.jim.server.config.SecurityConfig;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.reliable.PendingAckRegistry;
import org.jim.server.reliable.RetryScheduler;
import org.jim.server.processor.chat.JdbcReliableChatProcessor;
import org.jim.server.processor.login.JwtLoginProcessor;
import org.jim.server.protocol.ProtocolManager;
import org.jim.server.helper.redis.RedisMessageHelper;
import org.jim.server.security.JdbcAccountStore;
import org.jim.server.store.JdbcMessageStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tio.server.ServerTioConfig;
import org.tio.server.TioServer;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * J-IM服务端启动类
 * @author WChao
 *
 */
public class JimServer {

	private static Logger log = LoggerFactory.getLogger(JimServer.class);
	private TioServer tioServer = null;
	private ImServerConfig imServerConfig;
	private RetryScheduler retryScheduler;

	public JimServer(ImServerConfig imServerConfig){
		this.imServerConfig = imServerConfig;
	}
	
	public void init(ImServerConfig imServerConfig){
		System.setProperty("tio.default.read.buffer.size", String.valueOf(imServerConfig.getReadBufferSize()));
		if(imServerConfig.getMessageHelper() == null){
			imServerConfig.setMessageHelper(new RedisMessageHelper());
		}
		if(ImServerConfig.ON.equals(imServerConfig.getIsCluster())){
			imServerConfig.setIsStore(ImServerConfig.ON);
			if(imServerConfig.getCluster() == null){
				try{
					imServerConfig.setCluster(new RedisCluster(RedisClusterConfig.newInstance(ImConst.Topic.REDIS_CLUSTER_TOPIC_SUFFIX, RedissonTemplate.me().getRedissonClient())));
				}catch(Exception e){
					log.error("Connection cluster configuration is abnormal, please check",e);
				}
			}
		}
		initIndustrialization(imServerConfig);
		ProtocolManager.init();
		MetricsRegistry.inc("server.init");
		tioServer = new TioServer((ServerTioConfig)imServerConfig.getTioConfig());
	}

	/**
	 * 工业化一期装配：按配置注入 JDBC 消息存储与 JWT 登录处理器。
	 * 所有装配都是开关化的，默认不改变旧行为。
	 */
	private void initIndustrialization(ImServerConfig config){
		SecurityConfig securityConfig = config.getSecurityConfig();
		if(securityConfig == null){
			securityConfig = new SecurityConfig();
			config.setSecurityConfig(securityConfig);
		}
		PersistenceConfig persistenceConfig = config.getPersistenceConfig();
		if(persistenceConfig == null){
			persistenceConfig = new PersistenceConfig();
			config.setPersistenceConfig(persistenceConfig);
		}

		if(persistenceConfig.isJdbcEnabled() && persistenceConfig.getMessageStore() == null){
			persistenceConfig.setMessageStore(new JdbcMessageStore(
					persistenceConfig.getJdbcUrl(),
					persistenceConfig.getJdbcUser(),
					persistenceConfig.getJdbcPassword()));
		}
		if(persistenceConfig.isJdbcEnabled() && persistenceConfig.getMessageStore() != null){
			ChatReqHandler chatReqHandler = CommandManager.getCommand(Command.COMMAND_CHAT_REQ, ChatReqHandler.class);
			if(chatReqHandler != null){
				chatReqHandler.setSingleProcessor(new JdbcReliableChatProcessor(persistenceConfig.getMessageStore()));
				log.info("J-IM reliable message store enabled: MySQL");
			}
		}

		if(securityConfig.isJwtEnabled()){
			if(securityConfig.getAccountStore() == null && persistenceConfig.isJdbcEnabled()){
				securityConfig.setAccountStore(new JdbcAccountStore(
						persistenceConfig.getJdbcUrl(),
						persistenceConfig.getJdbcUser(),
						persistenceConfig.getJdbcPassword()));
			}
			LoginReqHandler loginReqHandler = CommandManager.getCommand(Command.COMMAND_LOGIN_REQ, LoginReqHandler.class);
			if(loginReqHandler != null){
				if(securityConfig.getAccountStore() != null){
					loginReqHandler.setSingleProcessor(new JwtLoginProcessor(
							securityConfig.getAccountStore(), securityConfig.tokenProvider()));
					log.info("J-IM security mode enabled: JWT");
				}else{
					log.warn("JWT mode enabled but no AccountStore configured; login will fail. "
							+ "Set jim.store.jdbc.enabled=true or inject an AccountStore.");
				}
			}
		}

		initReliableDelivery(config, persistenceConfig);
	}

	/**
	 * 二期可靠投递装配：所有子能力都受 jim.reliable.* 开关控制，默认不改变旧行为。
	 */
	private void initReliableDelivery(ImServerConfig config, PersistenceConfig persistenceConfig){
		ReliableConfig reliableConfig = config.getReliableConfig();
		if(reliableConfig == null){
			reliableConfig = new ReliableConfig();
			config.setReliableConfig(reliableConfig);
		}
		if(!reliableConfig.isEnabled()){
			return;
		}
		PendingAckRegistry registry = new PendingAckRegistry();
		reliableConfig.setPendingAckRegistry(registry);

		if(reliableConfig.isRetryEnabled() && persistenceConfig.getMessageStore() != null){
			retryScheduler = new RetryScheduler(reliableConfig, registry, persistenceConfig.getMessageStore());
			retryScheduler.start();
			log.info("J-IM reliable delivery enabled: ack={}, retry={}, readReceipt={}, offlineAckDelete={}",
					reliableConfig.isAckEnabled(), reliableConfig.isRetryEnabled(),
					reliableConfig.isReadReceiptEnabled(), reliableConfig.isOfflineAckDeleteEnabled());
		}else{
			log.info("J-IM reliable delivery enabled: ack={}, readReceipt={}, offlineAckDelete={}, retry=off",
					reliableConfig.isAckEnabled(), reliableConfig.isReadReceiptEnabled(),
					reliableConfig.isOfflineAckDeleteEnabled());
		}
	}
	
	public void start() throws IOException {
		Stopwatch timeWatch = Stopwatch.createStarted();
		log.warn("J-IM Server start");
		init(imServerConfig);
		tioServer.start(this.imServerConfig.getBindIp(), this.imServerConfig.getBindPort());
		log.warn("J-IM Server started at address: {} time:{}ms", imServerConfig.getBindIp()+":"+imServerConfig.getBindPort(), timeWatch.elapsed(TimeUnit.MILLISECONDS));
	}
	
	public void stop(){
		if(retryScheduler != null){
			retryScheduler.stop();
			retryScheduler = null;
		}
		if(tioServer != null){
			tioServer.stop();
		}
	}
}
