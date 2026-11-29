package org.jim.core.packets;

/**
 * 二期可靠投递：已读回执请求体（cmd=23）。
 *
 * <p>不改变 TCP 帧格式与 cmd 1~20；仅新增 JSON body。</p>
 */
public class ReadReceiptBody extends Message {

    private static final long serialVersionUID = 1L;

    /** 已读用户ID。 */
    private String userId;

    /** 会话对端ID（私聊为发送方，群聊可为空）。 */
    private String peerId;

    /** 已读消息ID。 */
    private String msgId;

    /** 已读时间戳，缺省由服务端补当前时间。 */
    private Long readTime;

    public ReadReceiptBody() {
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getPeerId() {
        return peerId;
    }

    public void setPeerId(String peerId) {
        this.peerId = peerId;
    }

    public String getMsgId() {
        return msgId;
    }

    public void setMsgId(String msgId) {
        this.msgId = msgId;
    }

    public Long getReadTime() {
        return readTime;
    }

    public void setReadTime(Long readTime) {
        this.readTime = readTime;
    }

    public static Builder newBuilder() {
        return new Builder();
    }

    public static class Builder extends Message.Builder<ReadReceiptBody, Builder> {

        private String userId;
        private String peerId;
        private String msgId;
        private Long readTime;

        public Builder userId(String userId) {
            this.userId = userId;
            return this;
        }

        public Builder peerId(String peerId) {
            this.peerId = peerId;
            return this;
        }

        public Builder msgId(String msgId) {
            this.msgId = msgId;
            return this;
        }

        public Builder readTime(Long readTime) {
            this.readTime = readTime;
            return this;
        }

        @Override
        protected Builder getThis() {
            return this;
        }

        @Override
        public ReadReceiptBody build() {
            ReadReceiptBody body = new ReadReceiptBody();
            body.setId(this.id);
            body.setCmd(this.cmd);
            body.setCreateTime(this.createTime);
            body.setExtras(this.extras);
            body.setUserId(this.userId);
            body.setPeerId(this.peerId);
            body.setMsgId(this.msgId);
            body.setReadTime(this.readTime);
            return body;
        }
    }
}
