package com.yush.interviewdesk.service;

import org.springframework.ai.content.Media;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 图片型 PDF / 截图的视觉 OCR：把页面渲染成图片交给视觉模型逐页转录。
 * 事件：meta(页数/模型) → page(第几页) → token(逐字) → done(全文) / error
 */
@Service
public class OcrService {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(OcrService.class);

    private static final String SYSTEM = """
            你是简历 OCR 引擎，任务是把图片里的文字**原样**转录成纯文本。
            硬性要求：
            1. 只输出转录出来的文字，不要解释、不要总结、不要改写、不要加 markdown 代码块；
            2. 保持原有顺序与分节标题（如「教育经历」「专业技能」「实习经历」「项目经历」「荣誉奖项」）；
            3. 编号、日期、数字、邮箱、电话必须逐字照抄，不要补全或推测；
            4. 看不清的字用 ▢ 代替，**绝对不要编造**图片里没有的内容。
            """;

    private final PdfPageRenderer renderer;
    private final AiService aiService;
    private final int maxPages;
    private final int maxTokens;

    public OcrService(PdfPageRenderer renderer,
                      AiService aiService,
                      @Value("${app.vision.max-pages:5}") int maxPages,
                      @Value("${app.vision.max-tokens:4096}") int maxTokens) {
        this.renderer = renderer;
        this.aiService = aiService;
        this.maxPages = maxPages;
        this.maxTokens = maxTokens;
    }

    /** 上传文件 → 流式 OCR 文本 */
    public SseEmitter ocr(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空，请重新选择");
        }
        SseEmitter em = Sse.emitter();
        Mono.fromCallable(() -> preparePages(file))
                .subscribeOn(Schedulers.boundedElastic())
                .subscribe(pages -> run(em, pages, file.getOriginalFilename()),
                        err -> Sse.error(em, describe(err)));
        return em;
    }

    private List<byte[]> preparePages(MultipartFile file) throws Exception {
        String name = file.getOriginalFilename() == null ? "resume" : file.getOriginalFilename().toLowerCase();
        byte[] bytes = file.getBytes();
        if (name.endsWith(".pdf")) {
            List<byte[]> pages = renderer.render(bytes);
            if (pages.isEmpty()) throw new IllegalStateException("这份 PDF 没有可渲染的页面");
            if (pages.size() >= maxPages) {
                // 仅提示，不阻断：多页简历按前 maxPages 页识别
            }
            return pages;
        }
        if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")
                || name.endsWith(".webp") || name.endsWith(".bmp")) {
            return List.of(renderer.imageToJpeg(bytes));
        }
        throw new IllegalArgumentException("视觉识别只支持 PDF 或图片（PNG/JPG），Word / TXT 请用普通解析");
    }

    private void run(SseEmitter em, List<byte[]> pages, String fileName) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("pages", pages.size());
        meta.put("model", aiService.visionModel());
        meta.put("fileName", fileName);
        Sse.send(em, "meta", meta);

        StringBuilder[] pageTexts = new StringBuilder[pages.size()];
        Flux.range(0, pages.size())
                .concatMap(i -> {
                    StringBuilder sb = new StringBuilder();
                    Sse.send(em, "page", Map.of("index", i + 1, "total", pages.size()));
                    Media image = Media.builder()
                            .mimeType(MimeTypeUtils.IMAGE_JPEG)
                            .data(pages.get(i))
                            .build();
                    return aiService.streamVision(SYSTEM, userPrompt(i, pages.size()),
                                    List.of(image), 0.1, maxTokens)
                            .doOnNext(token -> {
                                sb.append(token);
                                Sse.send(em, "token", Map.of("text", token));
                            })
                            .doOnComplete(() -> {
                                pageTexts[i] = new StringBuilder(strip(sb.toString()));
                                LOG.info("OCR page {}/{} done, chars={}", i + 1, pages.size(), pageTexts[i].length());
                            })
                            .thenMany(Flux.empty());
                })
                .then()
                .subscribe(v -> {
                }, err -> Sse.error(em, describe(err)),
                        () -> {
                            String text = join(pageTexts);
                            if (text.length() < 20) {
                                Sse.error(em, "视觉模型没读出文字，可能是图片太模糊或页面为空白。请换清晰一点的图片，或直接把文字粘贴进来");
                                return;
                            }
                            Map<String, Object> done = new LinkedHashMap<>();
                            done.put("text", text);
                            done.put("chars", text.length());
                            done.put("pages", pages.size());
                            Sse.send(em, "done", done);
                            try {
                                em.complete();
                            } catch (Exception ignored) {
                            }
                        });
    }

    private String userPrompt(int index, int total) {
        if (total <= 1) {
            return "请把这张图片（简历）里的全部文字完整转录出来。";
        }
        return "这是简历的第 " + (index + 1) + " 页，共 " + total + " 页。请只转录本页的文字。";
    }

    private static String strip(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            if (nl > 0) t = t.substring(nl + 1);
            if (t.endsWith("```")) t = t.substring(0, t.length() - 3);
        }
        return t.trim();
    }

    private static String join(StringBuilder[] parts) {
        StringBuilder sb = new StringBuilder();
        for (StringBuilder p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append("\n\n");
            sb.append(p.toString().trim());
        }
        return sb.toString().trim();
    }

    private static String describe(Throwable e) {
        if (e instanceof IllegalArgumentException || e instanceof IllegalStateException) {
            return e.getMessage();
        }
        return AiService.describe(e);
    }

    /** 供 controller 判断是否为图片类文件（不依赖 Model 也能用） */
    public static boolean isImageFileName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".webp") || n.endsWith(".bmp");
    }

    static List<byte[]> empty() {
        return new ArrayList<>();
    }
}
