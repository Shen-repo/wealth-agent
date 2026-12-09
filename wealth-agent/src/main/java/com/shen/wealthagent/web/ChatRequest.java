package com.shen.wealthagent.web;

/**
 * 聊天请求体。
 *
 * @param message 用户消息内容
 * @param sessionId 会话ID（可空，为空时由服务端生成）
 * @param userId 客户ID（可空，为空时默认使用会话ID）
 *
 * @author shen
 * @since 2026-12-07
 */
public record ChatRequest(String message, String sessionId, String userId) {
}
