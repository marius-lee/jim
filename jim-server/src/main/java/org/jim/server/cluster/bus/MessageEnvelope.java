package org.jim.server.cluster.bus;

import com.alibaba.fastjson.JSON;
import org.jim.core.ImPacket;
import org.jim.core.cluster.ImClusterVO;
import org.jim.core.packets.Command;

import java.util.UUID;

/**
 * 跨节点消息信封。承载一期已有的 {@link ImClusterVO} 路由语义，
 * 并附加四期的 nodeId / zoneId / shardKey / targetType 标签。
 *
 * <p>不直接序列化 ImPacket（其中含有不可序列化的 channelContext），
 * 只保存 cmd + body，接收端重建干净包并设置 fromCluster=true，
 * 保证 TCP/WS 线格式与 cmd 1~20 完全不变。</p>
 */
public class MessageEnvelope implements java.io.Serializable {

    public static final String TYPE_USER = "USER";
    public static final String TYPE_GROUP = "GROUP";
    public static final String TYPE_IP = "IP";
    public static final String TYPE_CHANNEL = "CHANNEL";
    public static final String TYPE_ALL = "ALL";
    /** 独立网关把聊天消息转发给分片属主节点。 */
    public static final String TYPE_GATEWAY_CHAT = "GATEWAY_CHAT";

    private static final long serialVersionUID = 1L;

    private String id = UUID.randomUUID().toString();
    private String version = "1";
    private String clientId;
    private String nodeId;
    private String zoneId;
    private String shardKey;
    private String targetType = TYPE_ALL;
    private String target;
    private int cmd;
    private byte[] body;
    private Integer synSeq;

    /** 接收端缓存的重建包，不参与跨节点传输。 */
    private transient ImPacket packet;

    public MessageEnvelope() {
    }

    public static MessageEnvelope from(ImClusterVO vo, String nodeId, String zoneId,
                                       String shardKey, String targetType, String target) {
        MessageEnvelope envelope = new MessageEnvelope();
        envelope.setClientId(vo.getClientId());
        envelope.setNodeId(nodeId);
        envelope.setZoneId(zoneId);
        envelope.setShardKey(shardKey);
        envelope.setTargetType(targetType);
        envelope.setTarget(target);
        ImPacket source = vo.getPacket();
        if (source != null) {
            envelope.setCmd(source.getCommand() == null ? 0 : source.getCommand().getNumber());
            envelope.setBody(source.getBody() == null ? null : source.getBody().clone());
            envelope.setSynSeq(source.getSynSeq());
        }
        return envelope;
    }

    public ImPacket getPacket() {
        if (packet == null) {
            Command command = Command.forNumber(cmd);
            packet = new ImPacket(command, body == null ? null : body.clone());
            if (synSeq != null) {
                packet.setSynSeq(synSeq);
            }
            packet.setFromCluster(true);
        }
        return packet;
    }

    public ImClusterVO toClusterVO() {
        ImClusterVO vo = new ImClusterVO(getPacket());
        vo.setClientId(clientId);
        if (TYPE_USER.equals(targetType)) {
            vo.setUserId(target);
        } else if (TYPE_GROUP.equals(targetType)) {
            vo.setGroup(target);
        } else if (TYPE_IP.equals(targetType)) {
            vo.setIp(target);
        } else if (TYPE_CHANNEL.equals(targetType)) {
            vo.setChannelId(target);
        } else if (TYPE_ALL.equals(targetType)) {
            vo.setToAll(true);
        }
        return vo;
    }

    public byte[] toJsonBytes() {
        return JSON.toJSONBytes(this);
    }

    public static MessageEnvelope fromJsonBytes(byte[] bytes) {
        return JSON.parseObject(bytes, MessageEnvelope.class);
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public String getZoneId() {
        return zoneId;
    }

    public void setZoneId(String zoneId) {
        this.zoneId = zoneId;
    }

    public String getShardKey() {
        return shardKey;
    }

    public void setShardKey(String shardKey) {
        this.shardKey = shardKey;
    }

    public String getTargetType() {
        return targetType;
    }

    public void setTargetType(String targetType) {
        this.targetType = targetType;
    }

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public int getCmd() {
        return cmd;
    }

    public void setCmd(int cmd) {
        this.cmd = cmd;
    }

    public byte[] getBody() {
        return body;
    }

    public void setBody(byte[] body) {
        this.body = body;
    }

    public Integer getSynSeq() {
        return synSeq;
    }

    public void setSynSeq(Integer synSeq) {
        this.synSeq = synSeq;
    }
}
