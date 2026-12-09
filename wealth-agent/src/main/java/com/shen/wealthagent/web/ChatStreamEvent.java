package com.shen.wealthagent.web;

import java.util.List;

/**
 * SSE 流式聊天事件负载：delta 推送文本增量，done 推送调用链与耗时，error 推送异常提示。
 *
 * @param type 事件类型（delta / done / error）
 * @param content 文本内容（delta 为增量片段，error 为错误提示，done 为空串）
 * @param sessionId 会话ID
 * @param refused 是否被合规拒答
 * @param trace 调用链追溯信息（工具调用清单）
 * @param elapsedMs 处理耗时（毫秒）
 *
 * @author shen
 * @since 2026-12-08
 */
public record ChatStreamEvent(String type, String content, String sessionId, boolean refused,
        List<String> trace, long elapsedMs) {
}
