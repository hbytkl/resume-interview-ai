package com.yush.interviewdesk.dto;

/** 简历文本分析请求（文件解析后的文本，或用户直接粘贴的文本） */
public record AnalyzeRequest(String title, String text, String sourceType, String fileName) {
}
