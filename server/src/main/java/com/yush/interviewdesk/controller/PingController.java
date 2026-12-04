package com.yush.interviewdesk.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 连通性探针：验证 Spring AI -> OpenAI 兼容端点 -> 流式输出 这条链路是否真的通。
 * 验证通过后保留，方便排查模型/网络问题。
 */
@RestController
@RequestMapping("/api/ping")
public class PingController {

    private final ChatClient chatClient;

    @Value("${spring.ai.openai.chat.model:unknown}")
    private String model;

    public PingController(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @GetMapping
    public Map<String, Object> ping() {
        return Map.of("ok", true, "model", model);
    }

    @GetMapping(value = "/llm", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> pingLlm(@RequestParam(defaultValue = "用一句话介绍你自己") String q) {
        return chatClient.prompt()
                .system("你是一个简洁的助手，回答控制在 50 字以内。")
                .user(q)
                .options(OpenAiChatOptions.builder().temperature(0.3))
                .stream()
                .content();
    }
}
