package com.yush.interviewdesk.dto;

import java.time.Instant;

public record ResumeView(Long id, String title, String sourceType, String fileName,
                         Object parsed, Integer charCount, Instant createdAt, String preview) {
}
