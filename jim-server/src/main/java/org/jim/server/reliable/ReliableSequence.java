package org.jim.server.reliable;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 应用层消息序号生成器。与 t-io 的 synSeq 完全分离，仅放在 body.extras.seq 中。
 */
public final class ReliableSequence {

    private static final AtomicLong SEQUENCE = new AtomicLong(System.currentTimeMillis());

    private ReliableSequence() {
    }

    public static long next() {
        return SEQUENCE.incrementAndGet();
    }
}
