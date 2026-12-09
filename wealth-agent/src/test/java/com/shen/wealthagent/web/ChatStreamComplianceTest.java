package com.shen.wealthagent.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 聊天接口集成测试：验证入参校验与合规拒答在 HTTP / SSE 层的表现。
 *
 * <p>使用 local 模式与占位 key，拒答与校验路径都不会触发真实模型调用，可离线执行。</p>
 *
 * @author shen
 * @since 2026-12-08
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "mcp.client.mode=local",
                "agentscope.deepseek.api-key=test-key",
                "mcp.auth-token=test-token"
        })
class ChatStreamComplianceTest {

    /** 同步聊天接口路径。 */
    private static final String CHAT_URL = "/api/chat";

    /** 流式聊天接口路径。 */
    private static final String STREAM_URL = "/api/chat/stream";

    /** 单条消息长度上限，与 ChatController 保持一致。 */
    private static final int MAX_MESSAGE_LENGTH = 2000;

    /** 随机端口，由测试框架注入。 */
    @LocalServerPort
    private int port;

    /**
     * 命中合规红线时同步接口直接返回拒答，不调用模型。
     */
    @Test
    void chat_refusalMessage_returnsRefusedResponse() throws Exception {
        HttpResponse<String> response = post(CHAT_URL, "{\"message\":\"保证收益\"}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"refused\":true").contains("收益承诺");
    }

    /**
     * 流式接口命中合规红线时先推 delta 再推 done，前端无需为拒答单独分支。
     */
    @Test
    void chatStream_refusalMessage_streamsDeltaThenDone() throws Exception {
        HttpResponse<String> response = post(STREAM_URL, "{\"message\":\"这只产品保本吗\"}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type"))
                .hasValueSatisfying(value -> assertThat(value).contains("text/event-stream"));

        String body = response.body();
        int deltaIndex = body.indexOf("\"type\":\"delta\"");
        int doneIndex = body.indexOf("\"type\":\"done\"");
        assertThat(deltaIndex).isNotNegative();
        assertThat(doneIndex).isGreaterThan(deltaIndex);
        assertThat(body).contains("\"refused\":true");
    }

    /**
     * 空白消息在进入合规判定前就被拒绝，返回 400。
     */
    @Test
    void chat_blankMessage_returnsBadRequest() throws Exception {
        assertThat(post(CHAT_URL, "{\"message\":\"  \"}").statusCode()).isEqualTo(400);
    }

    /**
     * 超过长度上限的消息返回 400。
     */
    @Test
    void chat_tooLongMessage_returnsBadRequest() throws Exception {
        String longMessage = "a".repeat(MAX_MESSAGE_LENGTH + 1);

        assertThat(post(CHAT_URL, "{\"message\":\"" + longMessage + "\"}").statusCode()).isEqualTo(400);
    }

    /**
     * 发送 JSON POST 请求并读取完整响应体。
     *
     * @param path 请求路径
     * @param body JSON 请求体
     * @return HTTP 响应
     * @throws Exception 网络异常
     */
    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
