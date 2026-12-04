package com.yush.interviewdesk.dto;

import java.time.Instant;

public record IntroView(Long id, Long resumeId, String scene, String style, String duration,
                        String focusArea, String content, Instant createdAt) {
}
