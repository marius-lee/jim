package org.jim.server.store;

import com.alibaba.fastjson.JSON;
import org.jim.core.packets.ChatBody;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * MySQL 可靠消息存储实现。
 * 一期直连 DriverManager；三期可通过 DataSource 构造器接入连接池，并由 SqlMonitor 记录慢查询。
 */
public class JdbcMessageStore implements ReliableMessageStore {

    private static final int MAX_OFFLINE_LIMIT = 1000;
    private static final int MAX_HISTORY_LIMIT = 1000;

    private final String url;
    private final String user;
    private final String password;
    private final DataSource dataSource;

    static {
        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
            // JDBC 4 自动加载。
        }
    }

    public JdbcMessageStore(String url, String user, String password) {
        this(url, user, password, null);
    }

    public JdbcMessageStore(DataSource dataSource) {
        this(null, null, null, dataSource);
    }

    private JdbcMessageStore(String url, String user, String password, DataSource dataSource) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.dataSource = dataSource;
    }

    @Override
    public boolean save(final ChatBody chatBody) {
        if (chatBody == null || chatBody.getId() == null) {
            return false;
        }
        try {
            return SqlMonitor.execute("message.save", new SqlMonitor.SqlAction<Boolean>() {
                @Override
                public Boolean execute() throws SQLException {
                    String sql = "INSERT IGNORE INTO im_message"
                            + "(msg_id, chat_type, from_id, to_id, group_id, msg_type, content, create_time, extras) "
                            + "VALUES(?,?,?,?,?,?,?,?,?)";
                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                        bindMessage(ps, chatBody);
                        return Boolean.valueOf(ps.executeUpdate() > 0);
                    }
                }
            }).booleanValue();
        } catch (SQLException e) {
            throw new IllegalStateException("save message failed, msgId=" + chatBody.getId(), e);
        }
    }

    @Override
    public boolean exists(final String messageId) {
        if (messageId == null) {
            return false;
        }
        try {
            return SqlMonitor.execute("message.exists", new SqlMonitor.SqlAction<Boolean>() {
                @Override
                public Boolean execute() throws SQLException {
                    try (Connection conn = getConnection();
                         PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM im_message WHERE msg_id = ?")) {
                        ps.setString(1, messageId);
                        try (ResultSet rs = ps.executeQuery()) {
                            return Boolean.valueOf(rs.next());
                        }
                    }
                }
            }).booleanValue();
        } catch (SQLException e) {
            throw new IllegalStateException("check message failed, msgId=" + messageId, e);
        }
    }

    @Override
    public boolean enqueue(final String userId, final ChatBody chatBody) {
        if (userId == null || chatBody == null || chatBody.getId() == null) {
            return false;
        }
        try {
            return SqlMonitor.execute("message.enqueue", new SqlMonitor.SqlAction<Boolean>() {
                @Override
                public Boolean execute() throws SQLException {
                    String sql = "INSERT IGNORE INTO im_offline_queue"
                            + "(user_id, msg_id, chat_type, from_id, to_id, group_id, msg_type, content, create_time, extras) "
                            + "VALUES(?,?,?,?,?,?,?,?,?,?)";
                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, userId);
                        bindMessage(ps, chatBody, 2);
                        return Boolean.valueOf(ps.executeUpdate() > 0);
                    }
                }
            }).booleanValue();
        } catch (SQLException e) {
            throw new IllegalStateException("enqueue offline message failed, msgId=" + chatBody.getId(), e);
        }
    }

    @Override
    public List<ChatBody> offlineMessages(final String userId, final String peerId, final String groupId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        try {
            return SqlMonitor.execute("message.offline", new SqlMonitor.SqlAction<List<ChatBody>>() {
                @Override
                public List<ChatBody> execute() throws SQLException {
                    StringBuilder sql = new StringBuilder(
                            "SELECT msg_id, chat_type, from_id, to_id, group_id, msg_type, content, create_time, extras "
                                    + "FROM im_offline_queue WHERE user_id = ?");
                    List<Object> params = new ArrayList<Object>();
                    params.add(userId);

                    if (groupId != null && groupId.length() > 0) {
                        sql.append(" AND group_id = ?");
                        params.add(groupId);
                    } else if (peerId != null && peerId.length() > 0) {
                        sql.append(" AND ((from_id = ? AND to_id = ?) OR (from_id = ? AND to_id = ?))");
                        params.add(userId);
                        params.add(peerId);
                        params.add(peerId);
                        params.add(userId);
                    }
                    sql.append(" ORDER BY create_time ASC LIMIT ").append(MAX_OFFLINE_LIMIT);

                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                        bindParams(ps, params);
                        return readMessages(ps.executeQuery());
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("query offline messages failed, userId=" + userId, e);
        }
    }

    @Override
    public void confirmOffline(final String userId, final String messageId) {
        if (userId == null || messageId == null) {
            return;
        }
        try {
            SqlMonitor.execute("message.confirmOffline", new SqlMonitor.SqlAction<Object>() {
                @Override
                public Object execute() throws SQLException {
                    try (Connection conn = getConnection();
                         PreparedStatement ps = conn.prepareStatement(
                                 "DELETE FROM im_offline_queue WHERE user_id = ? AND msg_id = ?")) {
                        ps.setString(1, userId);
                        ps.setString(2, messageId);
                        ps.executeUpdate();
                        return null;
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("confirm offline message failed, msgId=" + messageId, e);
        }
    }

    @Override
    public void markDelivered(final String userId, final String messageId) {
        if (userId == null || messageId == null) {
            return;
        }
        try {
            SqlMonitor.execute("message.markDelivered", new SqlMonitor.SqlAction<Object>() {
                @Override
                public Object execute() throws SQLException {
                    String sql = "INSERT INTO im_offline_ack(user_id, msg_id, delivered_at, status, retry_count) "
                            + "VALUES(?,?,?,1,0) ON DUPLICATE KEY UPDATE "
                            + "delivered_at=VALUES(delivered_at), status=1, ack_at=NULL, retry_count=retry_count+1";
                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, userId);
                        ps.setString(2, messageId);
                        ps.setLong(3, System.currentTimeMillis());
                        ps.executeUpdate();
                        return null;
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("mark offline delivered failed, msgId=" + messageId, e);
        }
    }

    @Override
    public void markAcked(final String userId, final String messageId) {
        if (userId == null || messageId == null) {
            return;
        }
        try {
            SqlMonitor.execute("message.markAcked", new SqlMonitor.SqlAction<Object>() {
                @Override
                public Object execute() throws SQLException {
                    long now = System.currentTimeMillis();
                    String sql = "INSERT INTO im_offline_ack(user_id, msg_id, delivered_at, ack_at, status, retry_count) "
                            + "VALUES(?,?,?,?,2,0) ON DUPLICATE KEY UPDATE ack_at=VALUES(ack_at), status=2";
                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, userId);
                        ps.setString(2, messageId);
                        ps.setLong(3, now);
                        ps.setLong(4, now);
                        ps.executeUpdate();
                        return null;
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("mark offline acked failed, msgId=" + messageId, e);
        }
    }

    @Override
    public void markRead(final String userId, final String messageId, final Long readTime) {
        if (userId == null || messageId == null) {
            return;
        }
        try {
            SqlMonitor.execute("message.markRead", new SqlMonitor.SqlAction<Object>() {
                @Override
                public Object execute() throws SQLException {
                    String sql = "INSERT IGNORE INTO im_message_read(msg_id, user_id, read_time) VALUES(?,?,?)";
                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, messageId);
                        ps.setString(2, userId);
                        ps.setLong(3, readTime == null ? System.currentTimeMillis() : readTime.longValue());
                        ps.executeUpdate();
                        return null;
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("mark message read failed, msgId=" + messageId, e);
        }
    }

    @Override
    public List<ChatBody> historyMessages(final String userId, final String peerId, final String groupId,
                                          final Double beginTime, final Double endTime,
                                          final Integer offset, final Integer count) {
        try {
            return SqlMonitor.execute("message.history", new SqlMonitor.SqlAction<List<ChatBody>>() {
                @Override
                public List<ChatBody> execute() throws SQLException {
                    StringBuilder sql = new StringBuilder(
                            "SELECT msg_id, chat_type, from_id, to_id, group_id, msg_type, content, create_time, extras "
                                    + "FROM im_message WHERE 1=1");
                    List<Object> params = new ArrayList<Object>();

                    if (groupId != null && groupId.length() > 0) {
                        sql.append(" AND chat_type = 1 AND group_id = ?");
                        params.add(groupId);
                    } else if (peerId != null && peerId.length() > 0) {
                        sql.append(" AND chat_type = 2 AND ((from_id = ? AND to_id = ?) OR (from_id = ? AND to_id = ?))");
                        params.add(userId);
                        params.add(peerId);
                        params.add(peerId);
                        params.add(userId);
                    } else if (userId != null && userId.length() > 0) {
                        sql.append(" AND (from_id = ? OR to_id = ?)");
                        params.add(userId);
                        params.add(userId);
                    }

                    if (beginTime != null) {
                        sql.append(" AND create_time >= ?");
                        params.add(beginTime.longValue());
                    }
                    if (endTime != null) {
                        sql.append(" AND create_time <= ?");
                        params.add(endTime.longValue());
                    }
                    sql.append(" ORDER BY create_time DESC LIMIT ?,?");
                    int safeOffset = offset == null || offset.intValue() < 0 ? 0 : offset.intValue();
                    int safeCount = count == null || count.intValue() <= 0 ? 100 : Math.min(count.intValue(), MAX_HISTORY_LIMIT);
                    params.add(Integer.valueOf(safeOffset));
                    params.add(Integer.valueOf(safeCount));

                    try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                        bindParams(ps, params);
                        return readMessages(ps.executeQuery());
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("query history messages failed, userId=" + userId, e);
        }
    }

    private void bindMessage(PreparedStatement ps, ChatBody chatBody) throws SQLException {
        bindMessage(ps, chatBody, 1);
    }

    private void bindMessage(PreparedStatement ps, ChatBody chatBody, int startIndex) throws SQLException {
        ps.setString(startIndex, chatBody.getId());
        ps.setInt(startIndex + 1, chatBody.getChatType() == null ? 0 : chatBody.getChatType().intValue());
        ps.setString(startIndex + 2, chatBody.getFrom());
        ps.setString(startIndex + 3, chatBody.getTo());
        ps.setString(startIndex + 4, chatBody.getGroupId());
        ps.setInt(startIndex + 5, chatBody.getMsgType() == null ? 0 : chatBody.getMsgType().intValue());
        ps.setString(startIndex + 6, chatBody.getContent());
        ps.setLong(startIndex + 7, chatBody.getCreateTime() == null ? System.currentTimeMillis() : chatBody.getCreateTime().longValue());
        ps.setString(startIndex + 8,
                chatBody.getExtras() == null ? null : chatBody.getExtras().toJSONString());
    }

    private void bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
    }

    private List<ChatBody> readMessages(ResultSet rs) throws SQLException {
        List<ChatBody> result = new ArrayList<ChatBody>();
        while (rs.next()) {
            ChatBody body = ChatBody.newBuilder()
                    .from(rs.getString("from_id"))
                    .to(rs.getString("to_id"))
                    .chatType(rs.getInt("chat_type"))
                    .msgType(rs.getInt("msg_type"))
                    .content(rs.getString("content"))
                    .groupId(rs.getString("group_id"))
                    .build();
            body.setId(rs.getString("msg_id"));
            body.setCreateTime(rs.getLong("create_time"));
            String extras = rs.getString("extras");
            if (extras != null && extras.length() > 0) {
                body.setExtras(JSON.parseObject(extras));
            }
            result.add(body);
        }
        return result;
    }

    private Connection getConnection() throws SQLException {
        if (dataSource != null) {
            return dataSource.getConnection();
        }
        if (url == null || url.length() == 0) {
            throw new SQLException("jim.jdbc.url is not configured");
        }
        return DriverManager.getConnection(url, user, password);
    }
}
