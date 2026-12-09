package com.shen.wealthagent.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shen.wealthagent.compliance.ComplianceService;
import com.shen.wealthagent.trace.TraceCollector;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.message.Msg;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

/**
 * 聊天流式接口异常与断流单元测试：用 Mock 智能体替换模型调用，
 * 验证 error / done 事件互斥以及客户端断开时上游订阅被取消。
 *
 * @author shen
 * @since 2026-12-09
 */
class ChatControllerStreamTest {

    /** 正常咨询消息，不命中合规红线。 */
    private static final String NORMAL_MESSAGE = "介绍一下沪深300指数基金";

    /** Mock 的 Supervisor 智能体，只替换模型流式事件来源。 */
    private ReActAgent agent;

    /** 被测控制器，合规与调用链使用真实实现。 */
    private ChatController controller;

    /** 独立 MockMvc，不拉起 Spring 容器。 */
    private MockMvc mockMvc;

    /**
     * 每个用例重建 Mock 智能体与控制器，避免用例间共享可变状态。
     */
    @BeforeEach
    void setUp() {
        agent = mock(ReActAgent.class);
        controller = new ChatController(agent, new ComplianceService(), new TraceCollector());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
                .build();
    }

    /**
     * 模型流异常时只推 error，不推 done，避免前端把失败当正常结束。
     *
     * @throws Exception MockMvc 执行异常
     */
    @Test
    void chatStream_modelError_emitsErrorWithoutDone() throws Exception {
        when(agent.streamEvents(any(Msg.class), any(RuntimeContext.class)))
                .thenReturn(Flux.error(new IllegalStateException("模型不可用")));

        MvcResult result = mockMvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + NORMAL_MESSAGE + "\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"type\":\"error\"")))
                .andExpect(content().string(not(containsString("\"type\":\"done\""))));
    }

    /**
     * 模型正常结束时只推 done，不出现 error。
     *
     * @throws Exception MockMvc 执行异常
     */
    @Test
    void chatStream_normalCompletion_emitsDoneWithoutError() throws Exception {
        when(agent.streamEvents(any(Msg.class), any(RuntimeContext.class)))
                .thenReturn(Flux.empty());

        MvcResult result = mockMvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + NORMAL_MESSAGE + "\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"type\":\"done\"")))
                .andExpect(content().string(not(containsString("\"type\":\"error\""))));
    }

    /**
     * 客户端断开连接时，异步上下文完成应触发 onCompletion，取消上游模型订阅。
     *
     * @throws Exception MockMvc 执行异常
     */
    @Test
    void clientDisconnect_cancelsUpstreamSubscription() throws Exception {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        when(agent.streamEvents(any(Msg.class), any(RuntimeContext.class)))
                .thenReturn(Flux.<AgentEvent>never().doOnCancel(() -> cancelled.set(true)));

        MvcResult result = mockMvc.perform(post("/api/chat/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + NORMAL_MESSAGE + "\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        // 模拟客户端断开：完成异步上下文，容器会回调 emitter 的 onCompletion。
        result.getRequest().getAsyncContext().complete();

        assertThat(cancelled).isTrue();
    }

    /**
     * 超时由 Servlet 容器触发，单测中直接调用 emitter 上已注册的 timeout 回调，
     * 验证其动作确实是取消上游订阅。
     */
    @Test
    void emitterTimeout_cancelsUpstreamSubscription() {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        when(agent.streamEvents(any(Msg.class), any(RuntimeContext.class)))
                .thenReturn(Flux.<AgentEvent>never().doOnCancel(() -> cancelled.set(true)));

        SseEmitter emitter = controller.chatStream(new ChatRequest(NORMAL_MESSAGE, "s-2", "u-2"), null);
        Runnable timeoutCallback = (Runnable) readEmitterCallback(emitter, "timeoutCallback");
        timeoutCallback.run();

        assertThat(cancelled).isTrue();
    }

    /**
     * 连接异常由容器触发 onError，单测中直接调用已注册的 error 回调验证取消动作。
     */
    @Test
    @SuppressWarnings("unchecked")
    void emitterError_cancelsUpstreamSubscription() {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        when(agent.streamEvents(any(Msg.class), any(RuntimeContext.class)))
                .thenReturn(Flux.<AgentEvent>never().doOnCancel(() -> cancelled.set(true)));

        SseEmitter emitter = controller.chatStream(new ChatRequest(NORMAL_MESSAGE, "s-3", "u-3"), null);
        Consumer<Throwable> errorCallback =
                (Consumer<Throwable>) readEmitterCallback(emitter, "errorCallback");
        errorCallback.accept(new IllegalStateException("客户端异常断开"));

        assertThat(cancelled).isTrue();
    }

    /**
     * 读取 emitter 上注册的回调。回调字段是 Spring 内部实现，容器才负责触发；
     * 单测没有容器，只能直接取出回调执行。字段名变更时测试会明确失败，便于随升级修正。
     *
     * @param emitter 事件发射器
     * @param fieldName 回调字段名
     * @return 回调对象（Runnable 或 Consumer）
     */
    private static Object readEmitterCallback(SseEmitter emitter, String fieldName) {
        try {
            Field field = ResponseBodyEmitter.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(emitter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("读取 SseEmitter 回调失败：" + fieldName, e);
        }
    }
}
