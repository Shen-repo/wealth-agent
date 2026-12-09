package com.shen.wealthagent.trace;

import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/**
 * 可解释性中间件：在 ReAct 循环的 onActing / onModelCall 钩子上记录
 * 被调用的 MCP 工具清单（名称+入参）与模型调用次数，用于调用链追溯。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class TraceMiddleware implements MiddlewareBase {

    /** 调用链采集器。 */
    private final TraceCollector collector;

    /**
     * 构造追溯中间件，注入调用链采集器。
     *
     * @param collector 调用链采集器
     */
    public TraceMiddleware(TraceCollector collector) {
        this.collector = collector;
    }

    /**
     * 在智能体执行动作（工具调用）前，记录本次被调用的 MCP 工具清单。
     *
     * @param agent 当前智能体
     * @param ctx 运行时上下文（含会话ID）
     * @param input 动作输入（含工具调用列表）
     * @param next 后续处理函数
     * @return 事件流
     */
    @Override
    public Flux<AgentEvent> onActing(Agent agent, RuntimeContext ctx, ActingInput input,
            Function<ActingInput, Flux<AgentEvent>> next) {
        String sessionId = ctx == null ? null : ctx.getSessionId();
        for (ToolUseBlock tool : input.toolCalls()) {
            collector.recordToolCall(sessionId, tool.getName(), tool.getInput());
        }
        return next.apply(input);
    }

    /**
     * 在智能体发起模型调用前，累加一次模型调用计数。
     *
     * @param agent 当前智能体
     * @param ctx 运行时上下文（含会话ID）
     * @param input 模型调用输入
     * @param next 后续处理函数
     * @return 事件流
     */
    @Override
    public Flux<AgentEvent> onModelCall(Agent agent, RuntimeContext ctx, ModelCallInput input,
            Function<ModelCallInput, Flux<AgentEvent>> next) {
        String sessionId = ctx == null ? null : ctx.getSessionId();
        collector.recordModelCall(sessionId);
        return next.apply(input);
    }
}
