package com.shen.wealthagent.web;

import java.util.List;

/**
 * 聊天响应体。
 *
 * @param reply 回复内容
 * @param sessionId 会话ID
 * @param refused 是否被合规拒答
 * @param trace 调用链追溯信息（工具调用清单）
 * @param elapsedMs 处理耗时（毫秒）
 *
 * @author shen
 * @since 2026-12-07
 */
public record ChatResponse(String reply, String sessionId, boolean refused, List<String> trace, long elapsedMs) {
}
