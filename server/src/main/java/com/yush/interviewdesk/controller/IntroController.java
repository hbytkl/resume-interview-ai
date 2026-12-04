package com.yush.interviewdesk.controller;

import com.yush.interviewdesk.dto.IntroGenRequest;
import com.yush.interviewdesk.dto.IntroView;
import com.yush.interviewdesk.service.IntroService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/intros")
public class IntroController {

    private final IntroService introService;

    public IntroController(IntroService introService) {
        this.introService = introService;
    }

    /** 流式生成自我介绍：token 逐字推送，结束后返回落库结果 */
    @PostMapping(value = "/generate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter generate(@RequestBody IntroGenRequest req) {
        return introService.generate(req);
    }

    @GetMapping
    public List<IntroView> list(@RequestParam(required = false) Long resumeId) {
        return introService.list(resumeId);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable Long id) {
        introService.delete(id);
        return Map.of("ok", true);
    }
}
