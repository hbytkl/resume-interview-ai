package com.yush.interviewdesk.controller;

import com.yush.interviewdesk.dto.QuestionGenRequest;
import com.yush.interviewdesk.dto.QuestionView;
import com.yush.interviewdesk.service.QuestionService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }

    /** 流式生成：每解析出一道题就推一个 item 事件，前端逐张卡片渲染 */
    @PostMapping(value = "/generate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter generate(@RequestBody QuestionGenRequest req) {
        return questionService.generate(req);
    }

    @GetMapping
    public List<QuestionView> list(@RequestParam(required = false) Long resumeId) {
        return questionService.list(resumeId);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats(@RequestParam(required = false) Long resumeId) {
        return questionService.stats(resumeId);
    }

    @PatchMapping("/{id}/mastered")
    public QuestionView mastered(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Object v = body.get("mastered");
        return questionService.updateMastered(id, v instanceof Boolean b ? b : Boolean.valueOf(String.valueOf(v)));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable Long id) {
        questionService.delete(id);
        return Map.of("ok", true);
    }
}
