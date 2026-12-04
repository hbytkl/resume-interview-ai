package com.yush.interviewdesk.dto;

import java.time.Instant;

public record QuestionView(Long id, Long resumeId, String topic, String point, String question,
                           String answer, String difficulty, Boolean mastered, Instant createdAt) {
}
