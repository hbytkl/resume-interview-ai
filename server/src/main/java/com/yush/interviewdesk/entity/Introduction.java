package com.yush.interviewdesk.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "introduction", indexes = @Index(name = "idx_intro_resume", columnList = "resume_id"))
public class Introduction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resume_id")
    private Long resumeId;

    /** 初面 | 群面 | 技术面 | 终面 */
    @Column(length = 20, nullable = false)
    private String scene;

    @Column(length = 20)
    private String style;

    /** 30秒 | 1分钟 | 2分钟 | 3分钟 */
    @Column(length = 20)
    private String duration;

    @Column(name = "focus_area", length = 50)
    private String focusArea;

    @Column(columnDefinition = "MEDIUMTEXT", nullable = false)
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getResumeId() { return resumeId; }
    public void setResumeId(Long resumeId) { this.resumeId = resumeId; }

    public String getScene() { return scene; }
    public void setScene(String scene) { this.scene = scene; }

    public String getStyle() { return style; }
    public void setStyle(String style) { this.style = style; }

    public String getDuration() { return duration; }
    public void setDuration(String duration) { this.duration = duration; }

    public String getFocusArea() { return focusArea; }
    public void setFocusArea(String focusArea) { this.focusArea = focusArea; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
