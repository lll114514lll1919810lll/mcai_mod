package com.example.mcai.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ApiClient SSE 流式解析与错误响应解析单元测试。
 */
class ApiClientTest {

    @Test
    void parseStreamResponse_singleChunkedToolCall() {
        Stream<String> sse = Stream.of(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"search_knowledge_base\",\"arguments\":\"\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"query\\\":\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"redstone\\\"}\"}}]}}]}",
                "data: [DONE]"
        );

        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(sse);
        assertTrue(result.success());
        JsonObject msg = result.value();
        JsonArray calls = msg.getAsJsonArray("tool_calls");
        assertNotNull(calls);
        assertEquals(1, calls.size());
        JsonObject tc = calls.get(0).getAsJsonObject();
        assertEquals("call_1", tc.get("id").getAsString());
        JsonObject fn = tc.getAsJsonObject("function");
        assertEquals("search_knowledge_base", fn.get("name").getAsString());
        assertEquals("{\"query\":\"redstone\"}", fn.get("arguments").getAsString());
    }

    @Test
    void parseStreamResponse_multipleInterleavedToolCalls_preservedByIndex() {
        Stream<String> sse = Stream.of(
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":1,\"id\":\"call_b\",\"function\":{\"name\":\"get_server_status\",\"arguments\":\"\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_a\",\"function\":{\"name\":\"execute_minecraft_command\",\"arguments\":\"{\\\"command\\\":\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":1,\"function\":{\"arguments\":\"{}\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"list\\\"}\"}}]}}]}",
                "data: [DONE]"
        );

        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(sse);
        assertTrue(result.success());
        JsonArray calls = result.value().getAsJsonArray("tool_calls");
        assertNotNull(calls);
        assertEquals(2, calls.size());

        JsonObject first = calls.get(0).getAsJsonObject();
        assertEquals("call_a", first.get("id").getAsString());
        assertEquals("execute_minecraft_command", first.getAsJsonObject("function").get("name").getAsString());
        assertEquals("{\"command\":\"list\"}", first.getAsJsonObject("function").get("arguments").getAsString());

        JsonObject second = calls.get(1).getAsJsonObject();
        assertEquals("call_b", second.get("id").getAsString());
        assertEquals("get_server_status", second.getAsJsonObject("function").get("name").getAsString());
        assertEquals("{}", second.getAsJsonObject("function").get("arguments").getAsString());
    }

    @Test
    void parseStreamResponse_accumulatesContentAndReasoning() {
        Stream<String> sse = Stream.of(
                "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"step 1 \"}}]}",
                "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"step 2\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\"world\"}}]}",
                "data: [DONE]"
        );

        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(sse);
        assertTrue(result.success());
        assertEquals("Hello world", result.value().get("content").getAsString());
        assertEquals("step 1 step 2", result.value().get("reasoning_content").getAsString());
    }

    @Test
    void parseStreamResponse_reasoningOnlyFallsBackToContent() {
        Stream<String> sse = Stream.of(
                "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"only reasoning\"}}]}",
                "data: [DONE]"
        );

        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(sse);
        assertTrue(result.success());
        assertEquals("only reasoning", result.value().get("content").getAsString());
        assertEquals("only reasoning", result.value().get("reasoning_content").getAsString());
    }

    @Test
    void parseStreamResponse_emptyStreamReturnsError() {
        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(Stream.of("data: [DONE]"));
        assertFalse(result.success());
        assertEquals("empty stream response", result.error());
    }

    @Test
    void parseStreamResponse_skipsMalformedChunksGracefully() {
        Stream<String> sse = Stream.of(
                ": keep-alive",
                "data: {not-valid-json",
                "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}",
                "data: [DONE]"
        );

        ApiResult<JsonObject> result = ApiClient.parseStreamResponse(sse);
        assertTrue(result.success());
        assertEquals("ok", result.value().get("content").getAsString());
    }

    @Test
    void parseErrorResponseString_parsesJsonErrorAndHandlesNonJsonOrNullSafe() {
        ApiResult<JsonObject> jsonErr = ApiClient.parseErrorResponseString(
                429, "{\"error\":{\"message\":\"rate limit exceeded\"}}");
        assertFalse(jsonErr.success());
        assertEquals("rate limit exceeded", jsonErr.error());

        ApiResult<JsonObject> nullMsgErr = ApiClient.parseErrorResponseString(
                500, "{\"error\":{\"message\":null}}");
        assertFalse(nullMsgErr.success());
        assertEquals("HTTP 500", nullMsgErr.error());

        ApiResult<JsonObject> rawErr = ApiClient.parseErrorResponseString(502, "Bad Gateway");
        assertFalse(rawErr.success());
        assertEquals("HTTP 502", rawErr.error());
    }
}
