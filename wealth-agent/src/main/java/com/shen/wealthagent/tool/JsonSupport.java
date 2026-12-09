package com.shen.wealthagent.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 工具层公共 JSON 序列化支持：统一序列化行为与失败兜底，避免各工具类重复实现。
 *
 * @author shen
 * @since 2026-12-08
 */
public final class JsonSupport {

    private static final Logger log = LoggerFactory.getLogger(JsonSupport.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 私有构造器，禁止实例化本工具类。
     */
    private JsonSupport() {
    }

    /**
     * 将对象序列化为 JSON 字符串；序列化失败时记录日志并返回固定错误串。
     *
     * @param value 待序列化的对象，可为 null
     * @return 成功时为对象对应的 JSON；失败时为 {@code {"error":"serialize_failed"}}
     */
    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            log.error("JSON 序列化失败，类型={}", value == null ? "null" : value.getClass().getName(), e);
            return "{\"error\":\"serialize_failed\"}";
        }
    }
}
