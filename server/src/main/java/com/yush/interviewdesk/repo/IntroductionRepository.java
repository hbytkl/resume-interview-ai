package com.yush.interviewdesk.repo;

import com.yush.interviewdesk.entity.Introduction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface IntroductionRepository extends JpaRepository<Introduction, Long> {
    List<Introduction> findAllByOrderByCreatedAtDesc();

    List<Introduction> findByResumeIdOrderByCreatedAtDesc(Long resumeId);

    void deleteByResumeId(Long resumeId);
}
