package org.jim.server.config;

import java.util.Properties;

/**
 * 四期规模化配置：独立网关、连接分片、一致性哈希、跨节点消息总线、多机房标签。
 *
 * <p>全部默认关闭/留空；关闭时服务端装配与一二三期完全一致，TCP/WS 包格式与 cmd 1~20 不变。</p>
 */
public class ScaleOutConfig {

    public static final String BUS_TYPE_REDIS = "redis";
    public static final String BUS_TYPE_KAFKA = "kafka";
    public static final String BUS_TYPE_PULSAR = "pulsar";
    public static final String BUS_TYPE_LOCAL = "local";

    private boolean gatewayEnabled = false;
    private boolean shardingEnabled = false;
    private int virtualNodes = 160;
    private String nodeId = "";
    /** 逗号分隔的节点 ID 列表，用于构建一致性哈希环；为空时仅把本地节点加入环。 */
    private String nodes = "";

    private boolean busEnabled = false;
    private String busType = BUS_TYPE_REDIS;
    private String busTopic = "jim-cluster-bus";
    private String busPropertiesFile = "";

    private String zoneId = "";
    private boolean preferLocalZone = false;

    /** 运行期由 MessageBusFactory 装载；不参与配置序列化。 */
    private transient Properties busProperties;

    public boolean isGatewayEnabled() {
        return gatewayEnabled;
    }

    public void setGatewayEnabled(boolean gatewayEnabled) {
        this.gatewayEnabled = gatewayEnabled;
    }

    public boolean isShardingEnabled() {
        return shardingEnabled;
    }

    public void setShardingEnabled(boolean shardingEnabled) {
        this.shardingEnabled = shardingEnabled;
    }

    public int getVirtualNodes() {
        return virtualNodes;
    }

    public void setVirtualNodes(int virtualNodes) {
        this.virtualNodes = virtualNodes;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public String getNodes() {
        return nodes;
    }

    public void setNodes(String nodes) {
        this.nodes = nodes;
    }

    public boolean isBusEnabled() {
        return busEnabled;
    }

    public void setBusEnabled(boolean busEnabled) {
        this.busEnabled = busEnabled;
    }

    public String getBusType() {
        return busType;
    }

    public void setBusType(String busType) {
        this.busType = busType;
    }

    public String getBusTopic() {
        return busTopic;
    }

    public void setBusTopic(String busTopic) {
        this.busTopic = busTopic;
    }

    public String getBusPropertiesFile() {
        return busPropertiesFile;
    }

    public void setBusPropertiesFile(String busPropertiesFile) {
        this.busPropertiesFile = busPropertiesFile;
    }

    public String getZoneId() {
        return zoneId;
    }

    public void setZoneId(String zoneId) {
        this.zoneId = zoneId;
    }

    public boolean isPreferLocalZone() {
        return preferLocalZone;
    }

    public void setPreferLocalZone(boolean preferLocalZone) {
        this.preferLocalZone = preferLocalZone;
    }

    public Properties getBusProperties() {
        return busProperties;
    }

    public void setBusProperties(Properties busProperties) {
        this.busProperties = busProperties;
    }
}
