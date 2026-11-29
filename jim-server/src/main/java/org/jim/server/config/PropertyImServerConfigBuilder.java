/**
 * 
 */
package org.jim.server.config;

import org.jim.core.http.HttpConfig;
import org.jim.core.utils.PropUtil;
import org.jim.core.ws.WsConfig;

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
				.build();
	}
}
