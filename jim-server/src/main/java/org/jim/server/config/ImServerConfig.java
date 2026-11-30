package org.jim.server.config;

import org.jim.core.ImHandler;
import org.jim.core.config.ImConfig;
import org.jim.core.http.HttpConfig;
import org.jim.core.listener.ImListener;
import org.jim.core.message.MessageHelper;
import org.jim.core.ws.WsConfig;
import org.jim.server.handler.DefaultImServerHandler;
import org.jim.server.handler.ImServerHandler;
import org.jim.server.handler.ImServerHandlerAdapter;
import org.jim.server.listener.DefaultImServerListener;
import org.jim.server.listener.ImServerListener;
import org.jim.server.listener.ImServerListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tio.core.ssl.SslConfig;
import org.tio.server.ServerTioConfig;

import java.util.Objects;

/**
 * @ClassName ImServerConfig
 * @Description TODO
 * @Author WChao
 * @Date 2020/1/4 10:40
 * @Version 1.0
 **/
public class ImServerConfig extends ImConfig {

    private static Logger log = LoggerFactory.getLogger(ImServerConfig.class);
    /**
     * 服务端消息处理器
     */
    private ImServerHandler imServerHandler;
    /**
     * 服务端消息监听器
     */
    private ImServerListener imServerListener;

    /**
     * 用户消息持久化助手;
     */
    private MessageHelper messageHelper;
    /**
     * http相关配置;
     */
    private HttpConfig httpConfig;
    /**
     * WebSocket相关配置;
     */
    private WsConfig wsConfig;
    /**
     * 安全配置（鉴权模式、JWT、账号体系）;
     */
    private SecurityConfig securityConfig;
    /**
     * 可信持久化配置（MySQL）;
     */
    private PersistenceConfig persistenceConfig;
    /**
     * 二期可靠投递配置（ACK/重试/已读回执）;
     */
    private ReliableConfig reliableConfig;
    /**
     * 三期治理与可观测配置;
     */
    private GovernanceConfig governanceConfig;
    /**
     * 三期连接池配置;
     */
    private PoolConfig poolConfig;
    /**
     * 四期规模化配置（网关/分片/消息总线/多机房）;
     */
    private ScaleOutConfig scaleOutConfig;
    /**
     * 开启
     */
    public static String ON = "on";
    /**
     * 关闭
     */
    public static String OFF = "off";
    /**
     * 是否开启持久化;
     */
    private String isStore = OFF;
    /**
     * 是否开启集群;
     */
    private String isCluster = OFF;
    /**
     * 是否开启SSL加密
     */
    private String isSSL = OFF;

    private ImServerConfig(ImServerHandler imServerHandler, ImServerListener imServerListener){
        setImServerHandler(imServerHandler);
        setImServerListener(imServerListener);
        this.tioConfig  = new ServerTioConfig(this.getName(), new ImServerHandlerAdapter(this.imServerHandler),new ImServerListenerAdapter(this.imServerListener));
        ImConfig.Global.set(this);
    }

    public static Builder newBuilder(){
        return new Builder();
    }

    @Override
    public ImHandler getImHandler() {
        return getImServerHandler();
    }

    @Override
    public ImListener getImListener() {
        return getImServerListener();
    }

    public static class Builder extends ImConfig.Builder<ImServerConfig, Builder>{

        private ImServerListener imServerListener;

        private MessageHelper messageHelper;

        private String isStore = OFF;

        private String isCluster = OFF;

        private String isSSL =  OFF;

        private HttpConfig httpConfig;

        private WsConfig wsConfig;

        private SecurityConfig securityConfig;

        private PersistenceConfig persistenceConfig;

        private ReliableConfig reliableConfig;

        private GovernanceConfig governanceConfig;

        private PoolConfig poolConfig;

        private ScaleOutConfig scaleOutConfig;

        @Override
        protected Builder getThis() {
            return this;
        }

        public Builder serverListener(ImServerListener imServerListener){
            this.imServerListener = imServerListener;
            return getThis();
        }

        public Builder messageHelper(MessageHelper messageHelper){
            this.messageHelper = messageHelper;
            return getThis();
        }

        public Builder isStore(String isStore){
            this.isStore = isStore;
            return getThis();
        }

        public Builder isCluster(String isCluster){
            this.isCluster = isCluster;
            return getThis();
        }

        public Builder isSSL(String isSSL){
            this.isSSL = isSSL;
            return getThis();
        }

        public Builder httConfig(HttpConfig httpConfig){
            this.httpConfig = httpConfig;
            return getThis();
        }

        public Builder wsConfig(WsConfig wsConfig){
            this.wsConfig = wsConfig;
            return getThis();
        }

        public Builder securityConfig(SecurityConfig securityConfig){
            this.securityConfig = securityConfig;
            return getThis();
        }

        public Builder persistenceConfig(PersistenceConfig persistenceConfig){
            this.persistenceConfig = persistenceConfig;
            return getThis();
        }

        public Builder reliableConfig(ReliableConfig reliableConfig){
            this.reliableConfig = reliableConfig;
            return getThis();
        }

        public Builder governanceConfig(GovernanceConfig governanceConfig){
            this.governanceConfig = governanceConfig;
            return getThis();
        }

        public Builder poolConfig(PoolConfig poolConfig){
            this.poolConfig = poolConfig;
            return getThis();
        }

        public Builder scaleOutConfig(ScaleOutConfig scaleOutConfig){
            this.scaleOutConfig = scaleOutConfig;
            return getThis();
        }

        @Override
        public ImServerConfig build(){
            ImServerConfig imServerConfig = new ImServerConfig(new DefaultImServerHandler(), this.imServerListener);
            imServerConfig.setBindIp(this.bindIp);
            imServerConfig.setBindPort(this.bindPort);
            imServerConfig.setReadBufferSize(this.readBufferSize);
            imServerConfig.setMessageHelper(this.messageHelper);
            imServerConfig.setIsStore(this.isStore);
            imServerConfig.setIsCluster(this.isCluster);
            imServerConfig.setIsSSL(this.isSSL);
            imServerConfig.setSslConfig(this.sslConfig);
            imServerConfig.setCluster(this.cluster);
            imServerConfig.setHttpConfig(this.httpConfig);
            imServerConfig.setWsConfig(this.wsConfig);
            imServerConfig.setSecurityConfig(this.securityConfig == null ? new SecurityConfig() : this.securityConfig);
            imServerConfig.setPersistenceConfig(this.persistenceConfig == null ? new PersistenceConfig() : this.persistenceConfig);
            imServerConfig.setReliableConfig(this.reliableConfig == null ? new ReliableConfig() : this.reliableConfig);
            imServerConfig.setGovernanceConfig(this.governanceConfig == null ? new GovernanceConfig() : this.governanceConfig);
            imServerConfig.setPoolConfig(this.poolConfig == null ? new PoolConfig() : this.poolConfig);
            imServerConfig.setScaleOutConfig(this.scaleOutConfig == null ? new ScaleOutConfig() : this.scaleOutConfig);
            imServerConfig.setHeartbeatTimeout(this.heartbeatTimeout);
            imServerConfig.setImGroupListener(this.imGroupListener);
            imServerConfig.setImUserListener(this.imUserListener);
            return imServerConfig;
        }
    }

    public ImServerListener getImServerListener() {
        return imServerListener;
    }

    public void setImServerHandler(ImServerHandler imServerHandler) {
        this.imServerHandler = imServerHandler;
        if(Objects.isNull(this.imServerHandler)){
            this.imServerHandler = new DefaultImServerHandler();
        }
    }

    public void setImServerListener(ImServerListener imServerListener) {
        this.imServerListener = imServerListener;
        if(Objects.isNull(this.imServerListener)){
            this.imServerListener = new DefaultImServerListener();
        }
    }

    public MessageHelper getMessageHelper() {
        return messageHelper;
    }

    public void setMessageHelper(MessageHelper messageHelper) {
        this.messageHelper = messageHelper;
    }

    public String getIsStore() {
        return isStore;
    }

    public void setIsStore(String isStore) {
        this.isStore = isStore;
    }

    public String getIsCluster() {
        return isCluster;
    }

    /**
     * 设置是否开启集群
     * @param isCluster
     */
    public void setIsCluster(String isCluster) {
        this.isCluster = isCluster;
    }

    public String getIsSSL() {
        return isSSL;
    }

    public void setIsSSL(String isSSL) {
        this.isSSL = isSSL;
    }

    public SslConfig getSslConfig() {
        return sslConfig;
    }

    public void setSslConfig(SslConfig sslConfig) {
        this.sslConfig = sslConfig;
        this.tioConfig.setSslConfig(sslConfig);
    }

    public HttpConfig getHttpConfig() {
        return httpConfig;
    }

    public void setHttpConfig(HttpConfig httpConfig) {
        this.httpConfig = httpConfig;
    }

    public WsConfig getWsConfig() {
        return wsConfig;
    }

    public void setWsConfig(WsConfig wsConfig) {
        this.wsConfig = wsConfig;
    }

    public ImServerHandler getImServerHandler() {
        return imServerHandler;
    }

    public SecurityConfig getSecurityConfig() {
        return securityConfig;
    }

    public void setSecurityConfig(SecurityConfig securityConfig) {
        this.securityConfig = securityConfig;
    }

    public PersistenceConfig getPersistenceConfig() {
        return persistenceConfig;
    }

    public void setPersistenceConfig(PersistenceConfig persistenceConfig) {
        this.persistenceConfig = persistenceConfig;
    }

    public ReliableConfig getReliableConfig() {
        return reliableConfig;
    }

    public void setReliableConfig(ReliableConfig reliableConfig) {
        this.reliableConfig = reliableConfig;
    }

    public GovernanceConfig getGovernanceConfig() {
        return governanceConfig;
    }

    public void setGovernanceConfig(GovernanceConfig governanceConfig) {
        this.governanceConfig = governanceConfig;
    }

    public PoolConfig getPoolConfig() {
        return poolConfig;
    }

    public void setPoolConfig(PoolConfig poolConfig) {
        this.poolConfig = poolConfig;
    }

    public ScaleOutConfig getScaleOutConfig() {
        return scaleOutConfig;
    }

    public void setScaleOutConfig(ScaleOutConfig scaleOutConfig) {
        this.scaleOutConfig = scaleOutConfig;
    }
}
