package com.shen.wealthagent.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shen.wealthagent.compliance.ComplianceService;
import com.shen.wealthagent.trace.TraceCollector;
import com.shen.wealthagent.trace.TraceCollector.Trace;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

/**
 * 对外聊天接口：接收用户消息，经合规前置判定后交由 Supervisor 智能体作答，
 * 并返回回复内容与调用链追溯信息。
 *
 * <p>提供两个入口，共用消息校验、合规拦截、会话ID归一化与调用链采集逻辑，差异只在返回方式：</p>
 * <ul>
 *   <li>{@code POST /api/chat}：同步返回一次性 JSON，需等待模型完整作答（最长 60 秒），
 *       适合脚本或非交互式调用。</li>
 *   <li>{@code POST /api/chat/stream}：SSE 流式返回，先逐段推送 delta 文本增量，再推送 done 汇总，
 *       适合前端逐字渲染；整体超时上限 120 秒。</li>
 * </ul>
 *
 * @author shen
 * @since 2026-12-07
 */
@RestController
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    /** 单条用户消息最大长度，超过则拒绝请求。 */
    private static final int MAX_MESSAGE_LENGTH = 2000;
    /** SSE 流式响应的超时时间（毫秒）。 */
    private static final long STREAM_TIMEOUT_MS = 120_000L;
    /** SSE 事件负载的 JSON 序列化器。 */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * Supervisor 总调度智能体。
     */
    private final ReActAgent wealthAgent;
    /**
     * 合规拒答判定服务。
     */
    private final ComplianceService complianceService;
    /**
     * 调用链采集器。
     */
    private final TraceCollector traceCollector;

    /**
     * 构造聊天控制器，注入智能体、合规服务与调用链采集器。
     *
     * @param wealthAgent       Supervisor 总调度智能体
     * @param complianceService 合规拒答判定服务
     * @param traceCollector    调用链采集器
     */
    public ChatController(@Qualifier("wealthAgent") ReActAgent wealthAgent,
                          ComplianceService complianceService, TraceCollector traceCollector) {
        this.wealthAgent = wealthAgent;
        this.complianceService = complianceService;
        this.traceCollector = traceCollector;
    }

    /**
     * 同步处理一次聊天请求：命中合规红线则直接拒答，否则调用智能体并返回完整结果。
     *
     * <p>与流式入口共用校验、合规判定与调用链采集，区别在于本方法通过 {@code block}
     * 等待完整回复后一次性返回，因此不产生任何增量事件。</p>
     *
     * @param request 聊天请求（用户消息、会话ID、客户ID）
     * @param gatewayUserId 网关签名校验通过的用户标识，未经过网关时为 null
     * @return 聊天响应（回复、会话ID、是否拒答、调用链、耗时）
     */
    @PostMapping("/api/chat")
    public ChatResponse chat(@RequestBody ChatRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String gatewayUserId) {
        validateMessage(request.message());
        // 会话ID由前端传入以续接上下文，缺失时才新建；客户ID缺省沿用会话ID，保证工具侧始终有客户维度。
        String sessionId = blankToDefault(request.sessionId(), UUID.randomUUID().toString());
        String userId = resolveUserId(gatewayUserId, request.userId(), sessionId);

        // 前置合规/拒答判定：命中硬红线直接拦截，不进入模型
        Optional<String> refusal = complianceService.refuse(request.message());
        if (refusal.isPresent()) {
            return new ChatResponse(refusal.get(), sessionId, true, List.of(), 0L);
        }

        // sessionId 用于绑定 AgentStateStore 中持久化的会话状态，多轮对话据此续接；userId 供工具按客户维度取数。
        RuntimeContext ctx = RuntimeContext.builder()
                .sessionId(sessionId)
                .userId(userId)
                .build();

        // 调用链按 sessionId 隔离，先占位，后续由 TraceMiddleware 把工具调用与模型调用写入其中。
        traceCollector.start(sessionId);
        try {
            // 同步入口必须设置上限，避免模型或工具卡住时长时间占用请求线程。
            Msg reply = wealthAgent.call(request.message(), ctx)
                    .block(Duration.ofSeconds(60));
            String text = reply == null ? "" : reply.getTextContent();
            Trace trace = traceCollector.finish(sessionId);
            return new ChatResponse(text, sessionId, false, toTraceStrings(trace),
                    trace == null ? 0L : trace.elapsedMs());
        } catch (Exception e) {
            log.error("对话处理失败，sessionId={}", sessionId, e);
            // 不把内部异常与堆栈暴露给调用方，用固定兜底话术保持响应结构一致，同时仍回填已采集的调用链。
            Trace trace = traceCollector.finish(sessionId);
            return new ChatResponse("抱歉，服务暂时不可用，请稍后重试。", sessionId, false,
                    toTraceStrings(trace), trace == null ? 0L : trace.elapsedMs());
        }
    }

    /**
     * 以 SSE 流式方式处理聊天请求：逐段推送模型生成的文本增量，结束后推送调用链与耗时。
     *
     * <p>事件协议：name 为事件名，data 为 {@link ChatStreamEvent} 的 JSON（type/content/sessionId/refused/
     * trace/elapsedMs）。各事件含义如下：</p>
     * <ul>
     *   <li>{@code delta}：content 为文本增量片段，前端追加渲染，回答全文由多个 delta 拼成。</li>
     *   <li>{@code done}：content 为空，trace 为本轮工具调用清单（前端据此展示引用来源与溯源），
     *       elapsedMs 为总耗时，表示本轮正常结束。</li>
     *   <li>{@code error}：content 为兜底话术，表示服务侧异常，前端应进入失败态而非正常收尾。</li>
     * </ul>
     *
     * @param request 聊天请求（用户消息、会话ID、客户ID）
     * @param gatewayUserId 网关签名校验通过的用户标识，未经过网关时为 null
     * @return SSE 事件发射器（delta 文本增量 / done 完成 / error 异常）
     */
    @PostMapping(value = "/api/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody ChatRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String gatewayUserId) {
        // 1. 入参校验必须在创建 emitter 之前完成：此时抛 400 仍能返回标准 JSON 错误体。
        validateMessage(request.message());
        String sessionId = blankToDefault(request.sessionId(), UUID.randomUUID().toString());
        String userId = resolveUserId(gatewayUserId, request.userId(), sessionId);
        // 2. 先建 emitter 再调模型：emitter 本身就是要返回的响应体，也是后续所有事件的唯一出口；
        //    订阅一旦开始就可能立刻产生 delta，emitter 必须先就位承接。
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);

        // 3. 合规前置拦截：命中硬红线直接以 delta + done 收尾，不调模型、不消耗 token。
        //    仍复用同一套事件协议而非抛 400，前端无需为拒答单独分支，done 让其按正常结束收尾。
        Optional<String> refusal = complianceService.refuse(request.message());
        if (refusal.isPresent()) {
            sendEvent(emitter, "delta", new ChatStreamEvent("delta", refusal.get(), sessionId, true, List.of(), 0L));
            sendEvent(emitter, "done", new ChatStreamEvent("done", "", sessionId, true, List.of(), 0L));
            emitter.complete();
            return emitter;
        }

        // sessionId 绑定 AgentStateStore 中持久化的会话状态，多轮对话据此续接；userId 供工具按客户维度取数。
        RuntimeContext ctx = RuntimeContext.builder()
                .sessionId(sessionId)
                .userId(userId)
                .build();

        traceCollector.start(sessionId);
        // 4. 订阅 Agent 流式事件：这里只转发文本增量，工具调用等内部事件由 TraceMiddleware 记入调用链。
        Disposable disposable = wealthAgent.streamEvents(new UserMessage(request.message()), ctx)
                .subscribe(event -> {
                    if (event.getType() == AgentEventType.TEXT_BLOCK_DELTA) {
                        String delta = ((TextBlockDeltaEvent) event).getDelta();
                        // 过滤空白片段，避免向浏览器推送空 data 帧增加前端无效渲染。
                        if (delta != null && !delta.isEmpty()) {
                            sendEvent(emitter, "delta",
                                    new ChatStreamEvent("delta", delta, sessionId, false, List.of(), 0L));
                        }
                    }
                }, error -> {
                    // 5a. 异常终止：先取回并定稿调用链再发 error；不发 done，避免前端把失败当正常结束。
                    Trace trace = traceCollector.finish(sessionId);
                    sendEvent(emitter, "error", new ChatStreamEvent("error",
                            "抱歉，服务暂时不可用，请稍后重试。", sessionId, false,
                            toTraceStrings(trace), trace == null ? 0L : trace.elapsedMs()));
                    emitter.complete();
                }, () -> {
                    // 5b. 正常完成：finish 会移除并定稿该会话调用链，done 携带 trace 供前端展示溯源信息。
                    Trace trace = traceCollector.finish(sessionId);
                    sendEvent(emitter, "done", new ChatStreamEvent("done", "", sessionId, false,
                            toTraceStrings(trace), trace == null ? 0L : trace.elapsedMs()));
                    emitter.complete();
                });

        // 6. 释放：客户端断开、超时或出错时取消上游订阅，避免模型与工具在无人接收时继续执行。
        //    必须拿到 Disposable 之后才能绑定，因此放在订阅之后注册。
        emitter.onCompletion(disposable::dispose);
        emitter.onTimeout(disposable::dispose);
        emitter.onError(ex -> disposable.dispose());
        return emitter;
    }

    /**
     * 向 SSE 连接推送一条命名事件，负载序列化为 JSON 字符串。
     *
     * <p>显式序列化便于前端按事件名分发并稳定解析负载结构；写失败通常意味着客户端已断开，
     * 用 {@code completeWithError} 结束连接，交由上层回调释放上游订阅。</p>
     *
     * @param emitter SSE 事件发射器
     * @param name 事件名称
     * @param payload 事件负载
     */
    private static void sendEvent(SseEmitter emitter, String name, ChatStreamEvent payload) {
        try {
            emitter.send(SseEmitter.event().name(name).data(OBJECT_MAPPER.writeValueAsString(payload)));
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }

    /**
     * 将内部调用链转换为前端可直接展示的字符串列表，格式为 {@code 工具名(参数=值, ...)}。
     *
     * <p>trace 为空说明采集器未开启或已被取走，返回空列表而非 null，避免响应体出现 null 字段。</p>
     *
     * @param trace 调用链记录，可为 null
     * @return 工具调用描述列表
     */
    private static List<String> toTraceStrings(Trace trace) {
        if (trace == null) {
            return List.of();
        }
        return trace.toolCalls().stream()
                .map(tc -> tc.name() + "(" + formatParams(tc.params()) + ")")
                .collect(Collectors.toList());
    }

    /**
     * 把工具入参展开成 {@code key=value} 的逗号分隔文本，供前端直接展示。
     *
     * @param params 工具入参
     * @return 展开后的参数文本，无参数时为空串
     */
    private static String formatParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        return params.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(", "));
    }

    /**
     * 解析客户ID，优先级为网关身份、请求体 userId、会话ID。
     *
     * <p>网关身份来自 {@link AgentHttpGuardFilter} 签名校验后的请求头，可信度最高；
     * 未经过网关时沿用请求体，保证本地调试与既有调用方仍可用。</p>
     *
     * @param gatewayUserId 网关校验通过的用户标识，可为 null
     * @param bodyUserId 请求体携带的客户ID，可为 null
     * @param sessionId 会话ID，作为最终兜底
     * @return 非空白的客户ID
     */
    private static String resolveUserId(String gatewayUserId, String bodyUserId, String sessionId) {
        return blankToDefault(gatewayUserId, blankToDefault(bodyUserId, sessionId));
    }

    /**
     * 值为 null 或空白时回退默认值，统一处理前端未传字段与传空串两种情况。
     *
     * @param value 原始值
     * @param defaultValue 默认值
     * @return 非空白原值或默认值
     */
    private static String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value;
    }

    /**
     * 校验用户消息：不得为空或空白，且长度不超过 {@link #MAX_MESSAGE_LENGTH}。
     *
     * @param message 用户原始消息
     * @throws ResponseStatusException 消息为空或超长时以 400 状态抛出
     */
    private static void validateMessage(String message) {
        if (message == null || message.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message 不能为空");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message 长度不能超过 2000 字符");
        }
    }
}
