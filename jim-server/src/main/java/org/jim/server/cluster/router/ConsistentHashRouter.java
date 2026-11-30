package org.jim.server.cluster.router;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 四期一致性哈希路由：userId / groupId / channelId 映射到固定节点，
 * 虚拟节点降低扩缩容时的键迁移量。纯 JDK 实现，无外部依赖。
 */
public class ConsistentHashRouter {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final int virtualNodes;
    private final TreeMap<Long, String> ring = new TreeMap<Long, String>();
    private final List<String> nodes = new ArrayList<String>();

    public ConsistentHashRouter(int virtualNodes) {
        this.virtualNodes = virtualNodes > 0 ? virtualNodes : 160;
    }

    public void addNode(String nodeId) {
        if (nodeId == null || nodeId.length() == 0 || nodes.contains(nodeId)) {
            return;
        }
        nodes.add(nodeId);
        for (int i = 0; i < virtualNodes; i++) {
            byte[] digest = md5(nodeId + "#" + i);
            for (int h = 0; h < 4; h++) {
                ring.put(hash(digest, h), nodeId);
            }
        }
    }

    public void removeNode(String nodeId) {
        if (nodeId == null || !nodes.remove(nodeId)) {
            return;
        }
        for (int i = 0; i < virtualNodes; i++) {
            byte[] digest = md5(nodeId + "#" + i);
            for (int h = 0; h < 4; h++) {
                ring.remove(hash(digest, h));
            }
        }
    }

    public String route(String key) {
        if (key == null || ring.isEmpty()) {
            return null;
        }
        long hash = hash(md5(key), 0);
        Map.Entry<Long, String> entry = ring.ceilingEntry(Long.valueOf(hash));
        if (entry == null) {
            entry = ring.firstEntry();
        }
        return entry == null ? null : entry.getValue();
    }

    public List<String> nodes() {
        return new ArrayList<String>(nodes);
    }

    public int virtualNodes() {
        return virtualNodes;
    }

    private static long hash(byte[] digest, int index) {
        int offset = index * 4;
        return ((long) (digest[offset + 3] & 0xFF) << 24)
                | ((long) (digest[offset + 2] & 0xFF) << 16)
                | ((long) (digest[offset + 1] & 0xFF) << 8)
                | ((long) (digest[offset] & 0xFF));
    }

    private static byte[] md5(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            return digest.digest(text.getBytes(UTF8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 not available", e);
        }
    }
}
