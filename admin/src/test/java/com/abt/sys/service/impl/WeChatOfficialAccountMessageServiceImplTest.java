package com.abt.sys.service.impl;

import com.abt.sys.service.WeChatOfficialAccountMessageService.MiniProgram;
import com.abt.sys.service.WeChatOfficialAccountMessageService.TemplateMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus.*;
import static org.junit.jupiter.api.Assertions.*;

/** 验证服务号请求格式、凭据刷新和结果未知时的发送行为。 */
class WeChatOfficialAccountMessageServiceImplTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final Queue<JsonNode> tokenRequests = new ConcurrentLinkedQueue<>();
    private final Queue<JsonNode> messageRequests = new ConcurrentLinkedQueue<>();
    private final Queue<String> messageQueries = new ConcurrentLinkedQueue<>();
    private final Queue<String> tokenReplies = new ConcurrentLinkedQueue<>();
    private final Queue<String> messageReplies = new ConcurrentLinkedQueue<>();
    private HttpServer server;
    private WeChatOfficialAccountMessageServiceImpl service;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/cgi-bin/stable_token", exchange -> reply(exchange, tokenRequests, tokenReplies));
        server.createContext("/cgi-bin/message/template/send", exchange -> {
            messageQueries.add(exchange.getRequestURI().getQuery());
            reply(exchange, messageRequests, messageReplies);
        });
        server.start();
        service = newService("test-secret");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void sendsWithServiceAccountCredentialAndCachesIt() {
        tokenReplies.add("""
                {"access_token":"token-1","expires_in":7200}
                """);
        messageReplies.add("""
                {"errcode":0,"errmsg":"ok","msgid":9007199254740993}
                """);
        messageReplies.add("""
                {"errcode":0,"msgid":2}
                """);

        var result = service.sendTemplateMessage(message(new MiniProgram("wx-mini", "pages/internal/oa-todo/index")));
        assertEquals(ACCEPTED, result.status());
        assertEquals("9007199254740993", result.messageId());
        assertEquals(ACCEPTED, service.sendTemplateMessage(message(null)).status());

        var tokenBody = tokenRequests.remove();
        assertEquals("wx-service", tokenBody.path("appid").asText());
        assertFalse(tokenBody.path("force_refresh").asBoolean(true));
        assertTrue(tokenRequests.isEmpty());
        var first = messageRequests.remove();
        assertEquals("employee-openid", first.path("touser").asText());
        assertEquals("oa-template", first.path("template_id").asText());
        assertEquals("待办提醒", first.at("/data/thing1/value").asText());
        assertEquals("pages/internal/oa-todo/index", first.at("/miniprogram/pagepath").asText());
        assertFalse(messageRequests.remove().has("miniprogram"));
        assertEquals("access_token=token-1", messageQueries.remove());
    }

    @Test
    void refreshesOnceAfterWeChatExplicitlyRejectsAnExpiredToken() {
        tokenReplies.add("{\"access_token\":\"expired\",\"expires_in\":7200}");
        tokenReplies.add("{\"access_token\":\"fresh\",\"expires_in\":7200}");
        messageReplies.add("{\"errcode\":42001}");
        messageReplies.add("{\"errcode\":0,\"msgid\":9}");

        assertEquals(ACCEPTED, service.sendTemplateMessage(message(null)).status());
        assertEquals(2, tokenRequests.size());
        assertEquals("access_token=expired", messageQueries.remove());
        assertEquals("access_token=fresh", messageQueries.remove());
        assertTrue(messageQueries.isEmpty());
    }

    @Test
    void leavesAnUnconfirmedSendForTheCallerWithoutResending() {
        tokenReplies.add("{\"access_token\":\"token\",\"expires_in\":7200}");
        messageReplies.add("{\"errcode\":0}");

        assertEquals(UNKNOWN, service.sendTemplateMessage(message(null)).status());
        assertEquals(1, messageRequests.size());
    }

    @Test
    void doesNotCallWeChatWhenCredentialsAreMissing() {
        assertEquals(NOT_SENT, newService("").sendTemplateMessage(message(null)).status());
        assertTrue(tokenRequests.isEmpty());
        assertTrue(messageRequests.isEmpty());
    }

    private WeChatOfficialAccountMessageServiceImpl newService(String secret) {
        URI apiRoot = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new WeChatOfficialAccountMessageServiceImpl(HttpClient.newHttpClient(), mapper, apiRoot,
                "wx-service", secret);
    }

    private TemplateMessage message(MiniProgram miniProgram) {
        return new TemplateMessage("employee-openid", "oa-template", Map.of("thing1", "待办提醒"), miniProgram);
    }

    private void reply(HttpExchange exchange, Queue<JsonNode> requests, Queue<String> replies) throws IOException {
        try (exchange) {
            requests.add(mapper.readTree(exchange.getRequestBody()));
            String reply = replies.poll();
            byte[] body = (reply == null ? "" : reply).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(reply == null ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
