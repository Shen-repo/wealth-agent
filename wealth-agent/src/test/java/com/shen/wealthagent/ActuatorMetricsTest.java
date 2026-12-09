package com.shen.wealthagent;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 可观测性端点集成测试：验证 Prometheus 指标端点已暴露且包含 JVM 指标，
 * 同时确认健康检查端点保持可用。
 *
 * <p>使用随机端口拉起真实 Web 容器，避免依赖固定的 8080 端口与外部 MCP Server。</p>
 *
 * @author shen
 * @since 2026-12-09
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "mcp.client.mode=local",
        "agentscope.deepseek.api-key=test-key",
        "mcp.auth-token=test-token"
})
class ActuatorMetricsTest {

    /** JDK 内置 HTTP 客户端，避免额外引入测试依赖。 */
    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();

    /** 随机端口，由 Spring Boot 在测试启动时注入。 */
    @LocalServerPort
    private int port;

    /**
     * 校验 Prometheus 端点返回 200 且包含 JVM 指标，证明 MeterRegistry 已注册。
     *
     * @throws Exception HTTP 调用异常
     */
    @Test
    void prometheusEndpointExposesJvmMetrics() throws Exception {
        HttpResponse<String> response = get("/actuator/prometheus");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("jvm_memory_used_bytes");
    }

    /**
     * 校验健康检查端点仍然可用，避免指标接入影响容器探活。
     *
     * @throws Exception HTTP 调用异常
     */
    @Test
    void healthEndpointStillAvailable() throws Exception {
        HttpResponse<String> response = get("/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    /**
     * 向本机随机端口的指定路径发起 GET 请求。
     *
     * @param path 请求路径
     * @return HTTP 响应
     * @throws Exception 请求发送或响应读取异常
     */
    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

}
