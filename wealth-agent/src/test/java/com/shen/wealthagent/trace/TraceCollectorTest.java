package com.shen.wealthagent.trace;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * 调用链采集器测试：验证并发写入不丢记录，以及结束后清理行为。
 *
 * @author shen
 * @since 2026-12-09
 */
class TraceCollectorTest {

    @Test
    void concurrentRecords_areAllCollected() throws Exception {
        TraceCollector collector = new TraceCollector();
        collector.start("s1");
        int threads = 8;
        int perThread = 100;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        for (int j = 0; j < perThread; j++) {
                            collector.recordToolCall("s1", "tool", Map.of("index", j));
                            collector.recordModelCall("s1");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        TraceCollector.Trace trace = collector.finish("s1");

        assertThat(trace).isNotNull();
        assertThat(trace.toolCalls()).hasSize(threads * perThread);
        assertThat(trace.modelCalls()).isEqualTo(threads * perThread);
        assertThat(trace.elapsedMs()).isGreaterThanOrEqualTo(0L);
    }

    @Test
    void finish_removesTraceAndSecondFinishReturnsNull() {
        TraceCollector collector = new TraceCollector();
        collector.start("s2");

        assertThat(collector.finish("s2")).isNotNull();
        assertThat(collector.finish("s2")).isNull();
    }

    @Test
    void recordAfterFinish_isIgnored() {
        TraceCollector collector = new TraceCollector();
        collector.start("s3");
        collector.finish("s3");

        collector.recordToolCall("s3", "tool", Map.of());
        collector.recordModelCall("s3");

        assertThat(collector.finish("s3")).isNull();
    }
}
