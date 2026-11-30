package org.jim.server.cluster;

import org.jim.core.ImPacket;
import org.jim.core.cluster.ImCluster;
import org.jim.core.cluster.ImClusterVO;

/**
 * 基于消息总线的分片集群实现：方法签名与一期 RedisCluster 完全一致，
 * 但消息经由 MessageBusClusterConfig 按 shardKey 路由，避免全量广播。
 */
public class ShardedCluster extends ImCluster {

    public ShardedCluster(MessageBusClusterConfig clusterConfig) {
        super(clusterConfig);
    }

    @Override
    public void clusterToUser(String userId, ImPacket packet) {
        if (clusterConfig.isCluster2user()) {
            ImClusterVO vo = new ImClusterVO(packet);
            vo.setUserId(userId);
            clusterConfig.sendAsync(vo);
        }
    }

    @Override
    public void clusterToGroup(String group, ImPacket packet) {
        if (clusterConfig.isCluster2group()) {
            ImClusterVO vo = new ImClusterVO(packet);
            vo.setGroup(group);
            clusterConfig.sendAsync(vo);
        }
    }

    @Override
    public void clusterToIp(String ip, ImPacket packet) {
        if (clusterConfig.isCluster2ip()) {
            ImClusterVO vo = new ImClusterVO(packet);
            vo.setIp(ip);
            clusterConfig.sendAsync(vo);
        }
    }

    @Override
    public void clusterToChannelId(String channelId, ImPacket packet) {
        if (clusterConfig.isCluster2channelId()) {
            ImClusterVO vo = new ImClusterVO(packet);
            vo.setChannelId(channelId);
            clusterConfig.sendAsync(vo);
        }
    }
}
