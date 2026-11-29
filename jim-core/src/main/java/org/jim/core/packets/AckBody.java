package org.jim.core.packets;

import java.util.List;

/**
 * 二期可靠投递：客户端 ACK 请求体（cmd=21）。
 *
 * <p>老客户端不会发送该 cmd；字段全部通过 JSON body 承载，不改变 TCP 帧格式。
 * msgIds 与 seq 至少传一个；seq 用于服务端去重窗口。</p>
 */
public class AckBody extends Message {

    private static final long serialVersionUID = 1L;

    /** 确认方用户ID（通常是离线消息接收方）。 */
    private String userId;

    /** 已收到/已处理的消息ID列表。 */
    private List<String> msgIds;

    /** 应用层序号，非 t-io synSeq；用于幂等去重。 */
    private Long seq;

    public AckBody() {
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public List<String> getMsgIds() {
        return msgIds;
    }

    public void setMsgIds(List<String> msgIds) {
        this.msgIds = msgIds;
    }

    public Long getSeq() {
        return seq;
    }

    public void setSeq(Long seq) {
        this.seq = seq;
    }

    public static Builder newBuilder() {
        return new Builder();
    }

    public static class Builder extends Message.Builder<AckBody, Builder> {

        private String userId;
        private List<String> msgIds;
        private Long seq;

        public Builder userId(String userId) {
            this.userId = userId;
            return this;
        }

        public Builder msgIds(List<String> msgIds) {
            this.msgIds = msgIds;
            return this;
        }

        public Builder seq(Long seq) {
            this.seq = seq;
            return this;
        }

        @Override
        protected Builder getThis() {
            return this;
        }

        @Override
        public AckBody build() {
            AckBody body = new AckBody();
            body.setId(this.id);
            body.setCmd(this.cmd);
            body.setCreateTime(this.createTime);
            body.setExtras(this.extras);
            body.setUserId(this.userId);
            body.setMsgIds(this.msgIds);
            body.setSeq(this.seq);
            return body;
        }
    }
}
