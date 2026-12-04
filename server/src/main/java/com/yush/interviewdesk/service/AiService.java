package com.yush.interviewdesk.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 唯一的模型调用出口：所有业务都走 OpenAI 兼容协议 + 流式返回。
 * 文本模型与视觉模型可分别配置（视觉模型用于图片型 PDF 的 OCR）。
 */
@Service
public class AiService {

    private final ChatClient chatClient;
    private final String visionModel;
    private final boolean visionDisableThinking;

    public AiService(ChatClient.Builder builder,
                     @Value("${app.vision.model:glm-4.5v}") String visionModel,
                     @Value("${app.vision.disable-thinking:true}") boolean visionDisableThinking) {
        this.chatClient = builder.build();
        this.visionModel = visionModel;
        this.visionDisableThinking = visionDisableThinking;
    }

    /** 流式返回模型输出（逐 token） */
    public Flux<String> stream(String system, String user, double temperature) {
        return chatClient.prompt()
                .system(system)
                .user(user)
                .options(OpenAiChatOptions.builder().temperature(temperature))
                .stream()
                .content();
    }

    /**
     * 带图片的流式调用（视觉模型）。
     *
     * @param images 图片（JPEG/PNG 字节），会以 base64 形式发给 OpenAI 兼容端点
     */
    public Flux<String> streamVision(String system, String user, List<Media> images,
                                     double temperature, int maxTokens) {
        UserMessage message = UserMessage.builder()
                .text(user)
                .media(images)
                .build();
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
                .model(visionModel)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .timeout(java.time.Duration.ofSeconds(240));
        if (visionDisableThinking) {
            // 智谱 GLM 的思考模式会吃掉几十秒 + 大量 max_tokens，OCR 不需要它
            options.extraBody(java.util.Map.of("thinking", java.util.Map.of("type", "disabled")));
        }
        return chatClient.prompt()
                .system(system)
                .messages(message)
                .options(options)
                .stream()
                .content();
    }

    public String visionModel() {
        return visionModel;
    }

    /** 把底层异常翻译成用户能看懂的中文 */
    public static String describe(Throwable e) {
        String raw = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        String lower = raw.toLowerCase();
        if (lower.contains("401") || lower.contains("unauthorized") || lower.contains("invalid api key")
                || lower.contains("authentication")) {
            return "模型鉴权失败：API Key 无效或已过期，请检查 AI_API_KEY 环境变量";
        }
        if (lower.contains("403") || lower.contains("1220") || lower.contains("no permission")) {
            return "当前 Key 没有该模型权限，可在 application.yml 换一个视觉模型（如 glm-4v-plus）";
        }
        if (lower.contains("429") || lower.contains("rate limit") || lower.contains("quota")) {
            return "模型调用过于频繁或额度不足，请稍后重试";
        }
        if (lower.contains("timeout") || lower.contains("timed out")) {
            return "模型响应超时，请重试";
        }
        if (lower.contains("model") && (lower.contains("not found") || lower.contains("not exist"))) {
            return "模型不可用，请检查 application.yml 中的模型配置";
        }
        if (raw.length() > 300) raw = raw.substring(0, 300) + "…";
        return "模型调用失败：" + raw;
    }
}
