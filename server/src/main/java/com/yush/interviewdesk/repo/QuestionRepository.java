package com.yush.interviewdesk.repo;

import com.yush.interviewdesk.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    List<Question> findAllByOrderByCreatedAtDesc();

    List<Question> findByResumeIdOrderByCreatedAtDesc(Long resumeId);

    long countByResumeId(Long resumeId);

    long countByResumeIdAndMasteredTrue(Long resumeId);

    void deleteByResumeId(Long resumeId);
}
