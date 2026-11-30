package org.jim.server.cluster.bus;

import org.jim.core.cluster.ImClusterVO;
import org.jim.server.cluster.router.ConsistentHashRouter;
import org.jim.server.config.ScaleOutConfig;

/**
 * 四期规模化运行时门面。让命令处理器在不改动构造器的情况下读取网关/分片/机房状态。
 *
 * <p>未调用 configure() 时全部为默认值，行为与一二三期一致。</p>
 */
public final class ScaleOut {

    private static volatile ScaleOutConfig config = new ScaleOutConfig();
    private static volatile MessageBus bus;
    private static volatile ConsistentHashRouter router;
    private static volatile String localNodeId = ImClusterVO.CLIENT_ID;
    private static volatile String zoneId = "";
    private static volatile boolean preferLocalZone = false;

    private ScaleOut() {
    }

    public static void configure(ScaleOutConfig scaleOutConfig, MessageBus messageBus,
                                 ConsistentHashRouter consistentHashRouter, String nodeId) {
        config = scaleOutConfig == null ? new ScaleOutConfig() : scaleOutConfig;
        bus = messageBus;
        router = consistentHashRouter;
        localNodeId = nodeId == null || nodeId.length() == 0 ? ImClusterVO.CLIENT_ID : nodeId;
        zoneId = config.getZoneId() == null ? "" : config.getZoneId();
        preferLocalZone = config.isPreferLocalZone();
    }

    public static ScaleOutConfig config() {
        return config;
    }

    public static MessageBus bus() {
        return bus;
    }

    public static ConsistentHashRouter router() {
        return router;
    }

    public static String localNodeId() {
        return localNodeId;
    }

    public static String getZoneId() {
        return zoneId;
    }

    public static void setZoneId(String value) {
        zoneId = value == null ? "" : value;
    }

    public static boolean isPreferLocalZone() {
        return preferLocalZone;
    }

    public static void setPreferLocalZone(boolean value) {
        preferLocalZone = value;
    }

    public static boolean isGatewayEnabled() {
        return config.isGatewayEnabled();
    }

    public static boolean isShardingEnabled() {
        return config.isShardingEnabled();
    }

    /** 网关模式只有在消息总线可用时才真正生效，否则自动回退到单机处理。 */
    public static boolean isGatewayActive() {
        return config.isGatewayEnabled() && bus != null;
    }

    /** 是否由本节点负责该 key；未开启分片或未配置路由时一律返回 true。 */
    public static boolean owns(String key) {
        if (!config.isShardingEnabled() || router == null || key == null || key.length() == 0) {
            return true;
        }
        String owner = router.route(key);
        return owner == null || owner.equals(localNodeId);
    }

    public static void reset() {
        config = new ScaleOutConfig();
        bus = null;
        router = null;
        localNodeId = ImClusterVO.CLIENT_ID;
        zoneId = "";
        preferLocalZone = false;
    }
}
