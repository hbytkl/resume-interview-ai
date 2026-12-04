package com.yush.interviewdesk.controller;

import com.yush.interviewdesk.dto.AnalyzeRequest;
import com.yush.interviewdesk.dto.ExtractResult;
import com.yush.interviewdesk.dto.ResumeView;
import com.yush.interviewdesk.service.FileTextExtractor;
import com.yush.interviewdesk.service.OcrService;
import com.yush.interviewdesk.service.ResumeService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/resumes")
public class ResumeController {

    private final FileTextExtractor extractor;
    private final ResumeService resumeService;
    private final OcrService ocrService;

    public ResumeController(FileTextExtractor extractor, ResumeService resumeService, OcrService ocrService) {
        this.extractor = extractor;
        this.resumeService = resumeService;
        this.ocrService = ocrService;
    }

    /** 第一步：上传文件，后端抽出纯文本（不调模型，秒回）；图片型 PDF 返回 needOcr=true */
    @PostMapping(value = "/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExtractResult extract(@RequestPart("file") MultipartFile file) {
        return extractor.extract(file);
    }

    /** 图片型 PDF / 截图：调用视觉模型逐页 OCR，流式返回全文 */
    @PostMapping(value = "/ocr", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter ocr(@RequestPart("file") MultipartFile file) {
        return ocrService.ocr(file);
    }

    /** 第二步：把文本交给模型，流式返回结构化识别结果 */
    @PostMapping(value = "/analyze", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter analyze(@RequestBody AnalyzeRequest req) {
        return resumeService.analyze(req);
    }

    @GetMapping
    public List<ResumeView> list() {
        return resumeService.list();
    }

    @GetMapping("/{id}")
    public ResumeView get(@PathVariable Long id) {
        return resumeService.get(id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable Long id) {
        resumeService.delete(id);
        return Map.of("ok", true);
    }
}
