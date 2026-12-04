package com.yush.interviewdesk.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 模型输出的 JSON 容错解析：去代码块、截取首尾括号、兼容数组/对象 */
public final class JsonUtil {

    private JsonUtil() {
    }

    public static String stripFence(String text) {
        if (text == null) return "";
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstLineEnd = s.indexOf('\n');
            if (firstLineEnd > 0) s = s.substring(firstLineEnd + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }

    /** 从任意文本里尽力取出一个 JSON 对象 */
    public static JsonNode extractObject(ObjectMapper mapper, String text) throws Exception {
        String s = stripFence(text);
        try {
            JsonNode n = mapper.readTree(s);
            if (n.isObject()) return n;
        } catch (Exception ignored) {
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            JsonNode n = mapper.readTree(s.substring(start, end + 1));
            if (n.isObject()) return n;
        }
        throw new IllegalStateException("模型返回的不是有效 JSON");
    }

    /** 兜底：把整段文本按数组或 {questions:[...]} 解析 */
    public static JsonNode extractArray(ObjectMapper mapper, String text) {
        String s = stripFence(text);
        try {
            JsonNode n = mapper.readTree(s);
            if (n.isArray()) return n;
            if (n.isObject() && n.has("questions")) return n.get("questions");
        } catch (Exception ignored) {
        }
        int start = s.indexOf('[');
        int end = s.lastIndexOf(']');
        if (start >= 0 && end > start) {
            try {
                return mapper.readTree(s.substring(start, end + 1));
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
