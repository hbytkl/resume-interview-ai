package com.yush.interviewdesk.service;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/** SSE 发送小工具：断连时不抛异常打断模型流 */
public final class Sse {

    private Sse() {
    }

    public static SseEmitter emitter() {
        return new SseEmitter(0L);
    }

    public static void send(SseEmitter em, String event, Object data) {
        try {
            em.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception ignored) {
            // 客户端已断开，忽略
        }
    }

    public static void error(SseEmitter em, String message) {
        send(em, "error", Map.of("message", message));
        try {
            em.complete();
        } catch (Exception ignored) {
        }
    }
}
