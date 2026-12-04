package com.yush.interviewdesk.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "question", indexes = @Index(name = "idx_question_resume", columnList = "resume_id"))
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resume_id")
    private Long resumeId;

    @Column(length = 60)
    private String topic;

    /** 考察的核心知识点 */
    @Column(length = 200)
    private String point;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String question;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String answer;

    /** 基础 | 进阶 | 深入 */
    @Column(length = 10)
    private String difficulty;

    @Column(nullable = false)
    private Boolean mastered = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getResumeId() { return resumeId; }
    public void setResumeId(Long resumeId) { this.resumeId = resumeId; }

    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }

    public String getPoint() { return point; }
    public void setPoint(String point) { this.point = point; }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }

    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }

    public String getDifficulty() { return difficulty; }
    public void setDifficulty(String difficulty) { this.difficulty = difficulty; }

    public Boolean getMastered() { return mastered; }
    public void setMastered(Boolean mastered) { this.mastered = mastered; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
