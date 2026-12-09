package com.shen.wealthagent.trace;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 单次问答调用链采集器（按 sessionId 隔离）。
 * 由 TraceMiddleware 写入工具调用/模型调用，Controller 在调用结束后取出用于展示。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class TraceCollector {

    /**
     * 工具调用记录。
     *
     * @param name 工具名称
     * @param params 工具入参
     */
    public record ToolCall(String name, Map<String, Object> params) {
    }

    /**
     * 一次问答的调用链记录：包含工具调用清单、模型调用次数与总耗时。
     */
    public static final class Trace {
        /** 被调用的工具清单（名称 + 入参）。 */
        private final List<ToolCall> toolCalls = new ArrayList<>();
        /** 模型调用次数。 */
        private int modelCalls = 0;
        /** 调用开始时间戳（纳秒）。 */
        private final long startNanos = System.nanoTime();
        /** 调用总耗时（毫秒）。 */
        private long elapsedMs = 0;

        /**
         * 记录一次工具调用。
         *
         * @param name 工具名称
         * @param params 工具入参
         */
        void recordToolCall(String name, Map<String, Object> params) {
            toolCalls.add(new ToolCall(name, params));
        }

        /** 记录一次模型调用（调用次数加一）。 */
        void recordModelCall() {
            modelCalls++;
        }

        /** 结束调用链，计算并保存总耗时。 */
        void finish() {
            elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        }

        /**
         * 获取工具调用清单。
         *
         * @return 工具调用清单的只读副本
         */
        public List<ToolCall> toolCalls() {
            return List.copyOf(toolCalls);
        }

        /**
         * 获取模型调用次数。
         *
         * @return 模型调用次数
         */
        public int modelCalls() {
            return modelCalls;
        }

        /**
         * 获取调用总耗时。
         *
         * @return 调用总耗时（毫秒）
         */
        public long elapsedMs() {
            return elapsedMs;
        }
    }

    /** 按会话ID隔离的调用链缓存。 */
    private final Map<String, Trace> traces = new ConcurrentHashMap<>();

    /**
     * 为指定会话开启一条新的调用链。
     *
     * @param sessionId 会话ID
     */
    public void start(String sessionId) {
        traces.put(sessionId, new Trace());
    }

    /**
     * 记录指定会话的一次工具调用。
     *
     * @param sessionId 会话ID
     * @param name 工具名称
     * @param params 工具入参
     */
    public void recordToolCall(String sessionId, String name, Map<String, Object> params) {
        Trace t = traces.get(sessionId);
        if (t != null) {
            t.recordToolCall(name, params);
        }
    }

    /**
     * 记录指定会话的一次模型调用。
     *
     * @param sessionId 会话ID
     */
    public void recordModelCall(String sessionId) {
        Trace t = traces.get(sessionId);
        if (t != null) {
            t.recordModelCall();
        }
    }

    /**
     * 结束并取出指定会话的调用链。
     *
     * @param sessionId 会话ID
     * @return 该会话的调用链记录（不存在则为空）
     */
    public Trace finish(String sessionId) {
        Trace t = traces.remove(sessionId);
        if (t != null) {
            t.finish();
        }
        return t;
    }
}
