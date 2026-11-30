/**
 *
 */
package org.jim.server;

import com.google.common.base.Stopwatch;
import org.jim.core.ImConst;
import org.jim.core.cache.redis.RedissonTemplate;
import org.jim.core.cluster.ImClusterVO;
import org.jim.core.packets.Command;
import org.jim.server.cluster.MessageBusClusterConfig;
import org.jim.server.cluster.ShardedCluster;
import org.jim.server.cluster.bus.MessageBus;
import org.jim.server.cluster.bus.MessageBusFactory;
import org.jim.server.cluster.bus.ScaleOut;
import org.jim.server.cluster.redis.RedisCluster;
import org.jim.server.cluster.redis.RedisClusterConfig;
import org.jim.server.cluster.router.ConsistentHashRouter;
import org.jim.server.command.CommandManager;
import org.jim.server.command.handler.ChatReqHandler;
import org.jim.server.command.handler.LoginReqHandler;
import org.jim.server.config.GovernanceConfig;
import org.jim.server.config.ImServerConfig;
import org.jim.server.config.PersistenceConfig;
import org.jim.server.config.PoolConfig;
import org.jim.server.config.ReliableConfig;
import org.jim.server.config.ScaleOutConfig;
import org.jim.server.config.SecurityConfig;
import org.jim.server.governance.ConfigReloader;
import org.jim.server.governance.GracefulShutdown;
import org.jim.server.governance.Governance;
import org.jim.server.governance.RuntimeConfigRefresher;
import org.jim.server.helper.redis.RedisMessageHelper;
import org.jim.server.metrics.MetricsRegistry;
import org.jim.server.metrics.MicrometerBridge;
import org.jim.server.pool.SimpleConnectionPool;
import org.jim.server.processor.chat.GatewayChatProcessor;
import org.jim.server.processor.chat.JdbcReliableChatProcessor;
import org.jim.server.processor.login.JwtLoginProcessor;
import org.jim.server.protocol.ProtocolManager;
import org.jim.server.reliable.PendingAckRegistry;
import org.jim.server.reliable.RetryScheduler;
import org.jim.server.security.JdbcAccountStore;
import org.jim.server.store.JdbcMessageStore;
import org.jim.server.store.SqlMonitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tio.server.ServerTioConfig;
import org.tio.server.TioServer;

import javax.sql.DataSource;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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
	private DataSource ownedDataSource;
	private MessageBusClusterConfig ownedClusterConfig;
	private ConfigReloader configReloader;
	private Thread shutdownHook;
	private final AtomicBoolean initialized = new AtomicBoolean(false);
	private final AtomicBoolean stopping = new AtomicBoolean(false);

	public JimServer(ImServerConfig imServerConfig){
		this.imServerConfig = imServerConfig;
	}

	public void init(ImServerConfig imServerConfig){
		if (!initialized.compareAndSet(false, true)) {
			return;
		}
		System.setProperty("tio.default.read.buffer.size", String.valueOf(imServerConfig.getReadBufferSize()));
		if(imServerConfig.getMessageHelper() == null){
			imServerConfig.setMessageHelper(new RedisMessageHelper());
		}
		SecurityConfig securityConfig = ensureSecurityConfig(imServerConfig);
		PersistenceConfig persistenceConfig = ensurePersistenceConfig(imServerConfig);
		GovernanceConfig governanceConfig = ensureGovernanceConfig(imServerConfig);
		PoolConfig poolConfig = ensurePoolConfig(imServerConfig);
		ScaleOutConfig scaleOutConfig = ensureScaleOutConfig(imServerConfig);

		initGovernance(governanceConfig, poolConfig);
		initPool(persistenceConfig, poolConfig);
		initCluster(imServerConfig, scaleOutConfig);
		initIndustrialization(imServerConfig, securityConfig, persistenceConfig);
		ProtocolManager.init();
		MetricsRegistry.inc("server.init");
		tioServer = new TioServer((ServerTioConfig)imServerConfig.getTioConfig());
	}

	private SecurityConfig ensureSecurityConfig(ImServerConfig config) {
		SecurityConfig securityConfig = config.getSecurityConfig();
		if (securityConfig == null) {
			securityConfig = new SecurityConfig();
			config.setSecurityConfig(securityConfig);
		}
		return securityConfig;
	}

	private PersistenceConfig ensurePersistenceConfig(ImServerConfig config) {
		PersistenceConfig persistenceConfig = config.getPersistenceConfig();
		if (persistenceConfig == null) {
			persistenceConfig = new PersistenceConfig();
			config.setPersistenceConfig(persistenceConfig);
		}
		return persistenceConfig;
	}

	private GovernanceConfig ensureGovernanceConfig(ImServerConfig config) {
		GovernanceConfig governanceConfig = config.getGovernanceConfig();
		if (governanceConfig == null) {
			governanceConfig = new GovernanceConfig();
			config.setGovernanceConfig(governanceConfig);
		}
		return governanceConfig;
	}

	private PoolConfig ensurePoolConfig(ImServerConfig config) {
		PoolConfig poolConfig = config.getPoolConfig();
		if (poolConfig == null) {
			poolConfig = new PoolConfig();
			config.setPoolConfig(poolConfig);
		}
		return poolConfig;
	}

	private ScaleOutConfig ensureScaleOutConfig(ImServerConfig config) {
		ScaleOutConfig scaleOutConfig = config.getScaleOutConfig();
		if (scaleOutConfig == null) {
			scaleOutConfig = new ScaleOutConfig();
			config.setScaleOutConfig(scaleOutConfig);
		}
		return scaleOutConfig;
	}

	/** 三期治理装配：指标、Micrometer 桥接、限流熔断与配置热加载。 */
	private void initGovernance(GovernanceConfig governanceConfig, PoolConfig poolConfig) {
		Governance.configure(governanceConfig);
		SqlMonitor.configure(poolConfig);
		if (governanceConfig.isMicrometerEnabled()) {
			MicrometerBridge.bind();
		}
		if (governanceConfig.isConfigReloadEnabled()) {
			try {
				configReloader = new ConfigReloader(governanceConfig.getConfigReloadFile(),
						governanceConfig.getConfigReloadIntervalMs(),
						new RuntimeConfigRefresher(governanceConfig, poolConfig));
				configReloader.start();
			} catch (Exception e) {
				log.error("config reload enabled but initialization failed", e);
			}
		}
	}

	/** 三期连接池装配：内置池或业务注入的 DataSource 二选一。 */
	private void initPool(PersistenceConfig persistenceConfig, PoolConfig poolConfig) {
		if (!poolConfig.isEnabled() || poolConfig.getDataSource() != null) {
			return;
		}
		try {
			SimpleConnectionPool pool = new SimpleConnectionPool(
					persistenceConfig.getJdbcUrl(),
					persistenceConfig.getJdbcUser(),
					persistenceConfig.getJdbcPassword(),
					poolConfig.getMaxActive(),
					poolConfig.getMinIdle(),
					poolConfig.getMaxWaitMillis(),
					poolConfig.getValidationQuery());
			poolConfig.setDataSource(pool);
			ownedDataSource = pool;
			log.info("J-IM JDBC pool enabled: maxActive={}, minIdle={}, maxWaitMillis={}",
					poolConfig.getMaxActive(), poolConfig.getMinIdle(), poolConfig.getMaxWaitMillis());
		} catch (Exception e) {
			log.error("connection pool enabled but initialization failed; fallback to DriverManager", e);
		}
	}

	/** 四期集群装配：总线开启时替代一期 Redis topic 广播；关闭时保持原行为。 */
	private void initCluster(ImServerConfig config, ScaleOutConfig scaleOutConfig) {
		if (scaleOutConfig.isBusEnabled()) {
			try {
				MessageBus bus = MessageBusFactory.create(scaleOutConfig);
				String nodeId = scaleOutConfig.getNodeId() == null || scaleOutConfig.getNodeId().length() == 0
						? ImClusterVO.CLIENT_ID : scaleOutConfig.getNodeId();
				ConsistentHashRouter router = null;
				if (scaleOutConfig.isShardingEnabled()) {
					router = new ConsistentHashRouter(scaleOutConfig.getVirtualNodes());
					String nodes = scaleOutConfig.getNodes();
					if (nodes != null && nodes.trim().length() > 0) {
						for (String node : nodes.split(",")) {
							router.addNode(node.trim());
						}
					}
					if (router.nodes().isEmpty()) {
						router.addNode(nodeId);
					}
				}
				MessageBusClusterConfig clusterConfig = new MessageBusClusterConfig(
						bus, scaleOutConfig.getBusTopic(), nodeId, scaleOutConfig.getZoneId(),
						scaleOutConfig.isShardingEnabled(), router);
				clusterConfig.start();
				ownedClusterConfig = clusterConfig;
				config.setCluster(new ShardedCluster(clusterConfig));
				config.setIsCluster(ImServerConfig.ON);
				ScaleOut.configure(scaleOutConfig, bus, router, nodeId);
				log.info("J-IM scale-out enabled: gateway={}, sharding={}, bus={}, zone={}, nodeId={}",
						scaleOutConfig.isGatewayEnabled(), scaleOutConfig.isShardingEnabled(),
						scaleOutConfig.getBusType(), scaleOutConfig.getZoneId(), nodeId);
			} catch (Exception e) {
				log.error("message bus enabled but initialization failed; fallback to legacy cluster", e);
				scaleOutConfig.setBusEnabled(false);
				if (scaleOutConfig.isGatewayEnabled()) {
					log.warn("gateway mode disabled because message bus is unavailable");
					scaleOutConfig.setGatewayEnabled(false);
				}
				ScaleOut.configure(scaleOutConfig, null, null, null);
			}
		} else {
			ScaleOut.configure(scaleOutConfig, null, null, null);
		}

		if(ImServerConfig.ON.equals(config.getIsCluster())){
			config.setIsStore(ImServerConfig.ON);
			if(config.getCluster() == null){
				try{
					config.setCluster(new RedisCluster(RedisClusterConfig.newInstance(
							ImConst.Topic.REDIS_CLUSTER_TOPIC_SUFFIX, RedissonTemplate.me().getRedissonClient())));
				}catch(Exception e){
					log.error("Connection cluster configuration is abnormal, please check",e);
				}
			}
		}
	}

	/**
	 * 一至四期装配：按配置注入 JDBC 存储、JWT 登录处理器、可靠投递与网关处理器。
	 * 所有装配都是开关化的，默认不改变旧行为。
	 */
	private void initIndustrialization(ImServerConfig config, SecurityConfig securityConfig,
									   PersistenceConfig persistenceConfig){
		boolean gatewayActive = ScaleOut.isGatewayActive();
		if(config.getScaleOutConfig().isGatewayEnabled() && !gatewayActive){
			log.warn("jim.gateway.enabled=true is ignored because no message bus is available");
		}
		if(persistenceConfig.isJdbcEnabled() && persistenceConfig.getMessageStore() == null && !gatewayActive){
			persistenceConfig.setMessageStore(messageStore(persistenceConfig));
		}
		ChatReqHandler chatReqHandler = CommandManager.getCommand(Command.COMMAND_CHAT_REQ, ChatReqHandler.class);
		if(chatReqHandler != null){
			if(gatewayActive){
				chatReqHandler.setSingleProcessor(new GatewayChatProcessor());
				log.info("J-IM gateway mode enabled: chat messages are forwarded through the message bus");
			}else if(persistenceConfig.isJdbcEnabled() && persistenceConfig.getMessageStore() != null){
				chatReqHandler.setSingleProcessor(new JdbcReliableChatProcessor(persistenceConfig.getMessageStore()));
				log.info("J-IM reliable message store enabled: MySQL");
			}
		}

		if(securityConfig.isJwtEnabled()){
			if(securityConfig.getAccountStore() == null && persistenceConfig.isJdbcEnabled()){
				securityConfig.setAccountStore(accountStore(persistenceConfig));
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

	private JdbcMessageStore messageStore(PersistenceConfig persistenceConfig) {
		DataSource dataSource = config().getPoolConfig().getDataSource();
		if (dataSource != null) {
			return new JdbcMessageStore(dataSource);
		}
		return new JdbcMessageStore(persistenceConfig.getJdbcUrl(),
				persistenceConfig.getJdbcUser(), persistenceConfig.getJdbcPassword());
	}

	private JdbcAccountStore accountStore(PersistenceConfig persistenceConfig) {
		DataSource dataSource = config().getPoolConfig().getDataSource();
		if (dataSource != null) {
			return new JdbcAccountStore(dataSource);
		}
		return new JdbcAccountStore(persistenceConfig.getJdbcUrl(),
				persistenceConfig.getJdbcUser(), persistenceConfig.getJdbcPassword());
	}

	private ImServerConfig config() {
		return imServerConfig;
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
		if (imServerConfig.getGovernanceConfig().isGracefulEnabled() && shutdownHook == null) {
			shutdownHook = new Thread(new Runnable() {
				@Override
				public void run() {
					log.warn("J-IM graceful shutdown hook triggered");
					stop();
				}
			}, "jim-graceful-shutdown");
			Runtime.getRuntime().addShutdownHook(shutdownHook);
		}
		tioServer.start(this.imServerConfig.getBindIp(), this.imServerConfig.getBindPort());
		log.warn("J-IM Server started at address: {} time:{}ms", imServerConfig.getBindIp()+":"+imServerConfig.getBindPort(), timeWatch.elapsed(TimeUnit.MILLISECONDS));
	}

	/** 幂等停机：先排空连接与后台任务，再释放总线/连接池，最后由 t-io 硬停。 */
	public void stop(){
		if (!stopping.compareAndSet(false, true)) {
			return;
		}
		if (shutdownHook != null) {
			try {
				Runtime.getRuntime().removeShutdownHook(shutdownHook);
			} catch (IllegalStateException ignored) {
				// JVM 正在关闭时不能移除 hook，忽略即可。
			}
			shutdownHook = null;
		}
		GovernanceConfig governanceConfig = imServerConfig.getGovernanceConfig();
		if (governanceConfig != null && governanceConfig.isGracefulEnabled()) {
			GracefulShutdown.drain((ServerTioConfig) imServerConfig.getTioConfig(),
					governanceConfig.getGracefulTimeoutMs());
		}
		if(retryScheduler != null){
			retryScheduler.stop();
			retryScheduler = null;
		}
		if (configReloader != null) {
			configReloader.stop();
			configReloader = null;
		}
		if (ownedClusterConfig != null) {
			ownedClusterConfig.close();
			ownedClusterConfig = null;
		}
		if (ownedDataSource instanceof SimpleConnectionPool) {
			((SimpleConnectionPool) ownedDataSource).close();
		}
		ownedDataSource = null;
		if(tioServer != null){
			tioServer.stop();
		}
		MetricsRegistry.inc("server.stop");
	}
}
