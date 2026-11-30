/**
 * 
 */
package org.jim.server.config;

import org.jim.core.http.HttpConfig;
import org.jim.core.utils.Prop;
import org.jim.core.utils.PropUtil;
import org.jim.core.ws.WsConfig;

import java.io.File;

/**
 * @author WChao
 * 2018/08/26
 */
public class PropertyImServerConfigBuilder extends ImServerConfigBuilder<ImServerConfig,PropertyImServerConfigBuilder> {
	
	public PropertyImServerConfigBuilder(String file) {
		PropUtil.use(file);
	}
	
	@Override
	public PropertyImServerConfigBuilder configHttp(HttpConfig httpConfig)throws Exception{
		httpConfig.setBindPort(PropUtil.getInt("jim.port"));
		//设置web访问路径;html/css/js等的根目录，支持classpath:，也支持绝对路径
		httpConfig.setPageRoot(PropUtil.get("jim.http.page"));
		//不缓存资源;
		httpConfig.setMaxLiveTimeOfStaticRes(PropUtil.getInt("jim.http.max.live.time"));
		//设置j-im mvc扫描目录;
		httpConfig.setScanPackages(PropUtil.get("jim.http.scan.packages").split(","));
		return this;
	}

	@Override
	public PropertyImServerConfigBuilder configWs(WsConfig wsConfig)throws Exception{

		return this;
	}

	@Override
	protected PropertyImServerConfigBuilder getThis() {
		return this;
	}

	@Override
	public ImServerConfig build()throws Exception {
		super.build();

		SecurityConfig securityConfig = new SecurityConfig();
		securityConfig.setMode(PropUtil.get("jim.security.mode", SecurityConfig.MODE_SIMPLE));
		securityConfig.setJwtSecret(PropUtil.get("jim.security.jwt.secret", securityConfig.getJwtSecret()));
		securityConfig.setJwtIssuer(PropUtil.get("jim.security.jwt.issuer", securityConfig.getJwtIssuer()));
		securityConfig.setJwtTtlSeconds(PropUtil.getLong("jim.security.jwt.ttl.seconds", securityConfig.getJwtTtlSeconds()));
		securityConfig.setPasswordIterations(PropUtil.getInt("jim.security.password.iterations", securityConfig.getPasswordIterations()));

		PersistenceConfig persistenceConfig = new PersistenceConfig();
		persistenceConfig.setJdbcEnabled(PropUtil.getBoolean("jim.store.jdbc.enabled", Boolean.FALSE));
		persistenceConfig.setJdbcUrl(PropUtil.get("jim.jdbc.url", ""));
		persistenceConfig.setJdbcUser(PropUtil.get("jim.jdbc.user", ""));
		persistenceConfig.setJdbcPassword(PropUtil.get("jim.jdbc.password", ""));

		ReliableConfig reliableConfig = new ReliableConfig();
		reliableConfig.setEnabled(PropUtil.getBoolean("jim.reliable.enabled", Boolean.FALSE));
		reliableConfig.setAckEnabled(PropUtil.getBoolean("jim.reliable.ack.enabled", Boolean.FALSE));
		reliableConfig.setRetryEnabled(PropUtil.getBoolean("jim.reliable.retry.enabled", Boolean.FALSE));
		reliableConfig.setReadReceiptEnabled(PropUtil.getBoolean("jim.reliable.readReceipt.enabled", Boolean.FALSE));
		reliableConfig.setOfflineAckDeleteEnabled(PropUtil.getBoolean("jim.reliable.offline.ackDelete.enabled", Boolean.FALSE));
		reliableConfig.setRetryIntervalMs(PropUtil.getInt("jim.reliable.retry.interval.ms", reliableConfig.getRetryIntervalMs()));
		reliableConfig.setRetryMaxAttempts(PropUtil.getInt("jim.reliable.retry.maxAttempts", reliableConfig.getRetryMaxAttempts()));
		reliableConfig.setAckWindowSeconds(PropUtil.getInt("jim.reliable.ack.window.seconds", reliableConfig.getAckWindowSeconds()));

		GovernanceConfig governanceConfig = new GovernanceConfig();
		governanceConfig.setMetricsEnabled(PropUtil.getBoolean("jim.metrics.enabled", Boolean.FALSE));
		governanceConfig.setPrometheusEnabled(PropUtil.getBoolean("jim.metrics.prometheus.enabled", Boolean.FALSE));
		governanceConfig.setMicrometerEnabled(PropUtil.getBoolean("jim.metrics.micrometer.enabled", Boolean.FALSE));
		governanceConfig.setSlowQueryEnabled(PropUtil.getBoolean("jim.metrics.slowQuery.enabled", Boolean.FALSE));
		governanceConfig.setSlowQueryThresholdMs(PropUtil.getLong("jim.metrics.slowQuery.thresholdMs",
				governanceConfig.getSlowQueryThresholdMs()));
		governanceConfig.setRateLimitEnabled(PropUtil.getBoolean("jim.governance.rateLimit.enabled", Boolean.FALSE));
		String permitsPerSecond = PropUtil.get("jim.governance.rateLimit.permitsPerSecond");
		if (permitsPerSecond != null && permitsPerSecond.trim().length() > 0) {
			governanceConfig.setRateLimitPermitsPerSecond(Double.parseDouble(permitsPerSecond.trim()));
		}
		governanceConfig.setCircuitBreakerEnabled(PropUtil.getBoolean("jim.governance.circuitBreaker.enabled", Boolean.FALSE));
		governanceConfig.setCircuitBreakerFailureThreshold(PropUtil.getInt(
				"jim.governance.circuitBreaker.failureThreshold", governanceConfig.getCircuitBreakerFailureThreshold()));
		governanceConfig.setCircuitBreakerOpenMs(PropUtil.getLong("jim.governance.circuitBreaker.openMs",
				governanceConfig.getCircuitBreakerOpenMs()));
		governanceConfig.setGracefulEnabled(PropUtil.getBoolean("jim.graceful.enabled", Boolean.FALSE));
		governanceConfig.setGracefulTimeoutMs(PropUtil.getLong("jim.graceful.timeoutMs",
				governanceConfig.getGracefulTimeoutMs()));
		governanceConfig.setConfigReloadEnabled(PropUtil.getBoolean("jim.config.reload.enabled", Boolean.FALSE));
		governanceConfig.setConfigReloadFile(PropUtil.get("jim.config.reload.file", governanceConfig.getConfigReloadFile()));
		governanceConfig.setConfigReloadIntervalMs(PropUtil.getLong("jim.config.reload.intervalMs",
				governanceConfig.getConfigReloadIntervalMs()));

		PoolConfig poolConfig = new PoolConfig();
		poolConfig.setEnabled(PropUtil.getBoolean("jim.pool.enabled", Boolean.FALSE));
		poolConfig.setMaxActive(PropUtil.getInt("jim.pool.maxActive", poolConfig.getMaxActive()));
		poolConfig.setMinIdle(PropUtil.getInt("jim.pool.minIdle", poolConfig.getMinIdle()));
		poolConfig.setMaxWaitMillis(PropUtil.getLong("jim.pool.maxWaitMillis", poolConfig.getMaxWaitMillis()));
		poolConfig.setValidationQuery(PropUtil.get("jim.pool.validationQuery", poolConfig.getValidationQuery()));
		poolConfig.setSlowQueryEnabled(governanceConfig.isSlowQueryEnabled());
		poolConfig.setSlowQueryThresholdMs(governanceConfig.getSlowQueryThresholdMs());

		ScaleOutConfig scaleOutConfig = new ScaleOutConfig();
		scaleOutConfig.setGatewayEnabled(PropUtil.getBoolean("jim.gateway.enabled", Boolean.FALSE));
		scaleOutConfig.setShardingEnabled(PropUtil.getBoolean("jim.sharding.enabled", Boolean.FALSE));
		scaleOutConfig.setVirtualNodes(PropUtil.getInt("jim.sharding.virtualNodes", scaleOutConfig.getVirtualNodes()));
		scaleOutConfig.setNodeId(PropUtil.get("jim.sharding.nodeId", scaleOutConfig.getNodeId()));
		scaleOutConfig.setNodes(PropUtil.get("jim.sharding.nodes", scaleOutConfig.getNodes()));
		scaleOutConfig.setBusEnabled(PropUtil.getBoolean("jim.cluster.bus.enabled", Boolean.FALSE));
		scaleOutConfig.setBusType(PropUtil.get("jim.cluster.bus.type", scaleOutConfig.getBusType()));
		scaleOutConfig.setBusTopic(PropUtil.get("jim.cluster.bus.topic", scaleOutConfig.getBusTopic()));
		scaleOutConfig.setBusPropertiesFile(PropUtil.get("jim.cluster.bus.properties", scaleOutConfig.getBusPropertiesFile()));
		scaleOutConfig.setZoneId(PropUtil.get("jim.zone.id", scaleOutConfig.getZoneId()));
		scaleOutConfig.setPreferLocalZone(PropUtil.getBoolean("jim.zone.preferLocal", Boolean.FALSE));
		if (scaleOutConfig.isBusEnabled() && scaleOutConfig.getBusPropertiesFile() != null
				&& scaleOutConfig.getBusPropertiesFile().length() > 0) {
			File busProps = new File(scaleOutConfig.getBusPropertiesFile());
			if (busProps.isFile()) {
				scaleOutConfig.setBusProperties(new Prop(busProps).getProperties());
			} else {
				throw new IllegalArgumentException("jim.cluster.bus.properties file not found: " + busProps);
			}
		}

		return ImServerConfig.newBuilder()
				.bindIp(PropUtil.get("jim.bind.ip"))
				.bindPort(PropUtil.getInt("jim.port"))
				.heartbeatTimeout(PropUtil.getLong("jim.heartbeat.timeout"))
				.isStore(PropUtil.get("jim.store"))
				.httConfig(this.httpConfig)
				.wsConfig(this.wsConfig)
				.serverListener(this.serverListener)
				.isCluster(PropUtil.get("jim.cluster"))
				.isSSL(PropUtil.get("jim.ssl", ImServerConfig.OFF))
				.securityConfig(securityConfig)
				.persistenceConfig(persistenceConfig)
				.reliableConfig(reliableConfig)
				.governanceConfig(governanceConfig)
				.poolConfig(poolConfig)
				.scaleOutConfig(scaleOutConfig)
				.build();
	}
}
