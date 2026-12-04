package com.yush.interviewdesk.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.yush.interviewdesk.dto.QuestionGenRequest;
import com.yush.interviewdesk.dto.QuestionView;
import com.yush.interviewdesk.entity.Question;
import com.yush.interviewdesk.entity.Resume;
import com.yush.interviewdesk.repo.QuestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class QuestionService {

    private static final String SYSTEM = """
            你是资深技术面试官。请基于候选人简历预测技术面可能问到的题目，并给出可直接背诵的高质量参考答案。
            输出格式（严格遵守）：
            1. 每行输出一个完整的 JSON 对象，一行一题；
            2. 不要用数组包裹，不要 markdown 代码块，不要序号，不要任何解释文字；
            3. 每行字段：topic(知识点分类，如 Java/MySQL/Redis/项目架构), point(考察的核心知识点，20字内),
               question(题目), answer(参考答案，具体准确，120-200字), difficulty(只能是 基础/进阶/深入)。
            题目必须贴合简历里的技术栈和项目，不要出与技术栈无关的泛泛题。
            """;

    private final QuestionRepository questionRepository;
    private final ResumeService resumeService;
    private final AiService aiService;
    private final ObjectMapper mapper;

    public QuestionService(QuestionRepository questionRepository, ResumeService resumeService,
                           AiService aiService, ObjectMapper mapper) {
        this.questionRepository = questionRepository;
        this.resumeService = resumeService;
        this.aiService = aiService;
        this.mapper = mapper;
    }

    public List<QuestionView> list(Long resumeId) {
        List<Question> rows = resumeId == null
                ? questionRepository.findAllByOrderByCreatedAtDesc()
                : questionRepository.findByResumeIdOrderByCreatedAtDesc(resumeId);
        return rows.stream().map(this::toView).toList();
    }

    public QuestionView updateMastered(Long id, Boolean mastered) {
        Question q = questionRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("题目不存在"));
        q.setMastered(Boolean.TRUE.equals(mastered));
        return toView(questionRepository.save(q));
    }

    public void delete(Long id) {
        questionRepository.deleteById(id);
    }

    public Map<String, Object> stats(Long resumeId) {
        long total = resumeId == null ? questionRepository.count() : questionRepository.countByResumeId(resumeId);
        long done = resumeId == null ? 0 : questionRepository.countByResumeIdAndMasteredTrue(resumeId);
        return Map.of("total", total, "mastered", done);
    }

    /**
     * 流式生成题库：模型按「一行一题」输出，解析出一行就落库并推给前端，实现边生成边看。
     */
    public SseEmitter generate(QuestionGenRequest req) {
        if (req.resumeId() == null) throw new IllegalArgumentException("请先导入并选择一份简历");
        Resume resume = resumeService.getEntity(req.resumeId());
        int count = req.count() == null ? 8 : Math.min(Math.max(req.count(), 3), 20);
        String focus = (req.focus() == null || req.focus().isBlank()) ? "自动匹配简历技术栈，覆盖基础与项目深挖" : req.focus();

        String user = "候选人信息：\n" + resumeService.contextOf(resume)
                + "\n\n本次侧重方向：" + focus
                + "\n请生成 " + count + " 道技术面题目，一行一题。";

        SseEmitter em = Sse.emitter();
        Sse.send(em, "meta", Map.of("resumeId", resume.getId(), "count", count, "focus", focus));

        StringBuilder all = new StringBuilder();
        StringBuilder lineBuf = new StringBuilder();
        AtomicInteger saved = new AtomicInteger();

        Flux<String> flux = aiService.stream(SYSTEM, user, 0.7);
        flux.subscribe(
                token -> {
                    all.append(token);
                    lineBuf.append(token);
                    int idx;
                    while ((idx = lineBuf.indexOf("\n")) >= 0) {
                        String line = lineBuf.substring(0, idx);
                        lineBuf.delete(0, idx + 1);
                        if (handleLine(line, em, resume.getId())) saved.incrementAndGet();
                    }
                },
                err -> Sse.error(em, AiService.describe(err)),
                () -> {
                    if (!lineBuf.isEmpty() && handleLine(lineBuf.toString(), em, resume.getId())) {
                        saved.incrementAndGet();
                    }
                    if (saved.get() == 0) {
                        // 模型没按行输出时的兜底：整段当数组解析
                        saved.addAndGet(fallbackParse(all.toString(), em, resume.getId()));
                    }
                    Sse.send(em, "done", Map.of("count", saved.get(), "resumeId", resume.getId()));
                    em.complete();
                });
        return em;
    }

    private boolean handleLine(String rawLine, SseEmitter em, Long resumeId) {
        String line = rawLine == null ? "" : rawLine.trim();
        if (line.isEmpty() || line.startsWith("```")) return false;
        if (!line.startsWith("{") || !line.endsWith("}")) return false;
        try {
            JsonNode n = mapper.readTree(line);
            if (!n.hasNonNull("question")) return false;
            Question q = save(n, resumeId);
            Sse.send(em, "item", toView(q));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private int fallbackParse(String text, SseEmitter em, Long resumeId) {
        JsonNode arr = JsonUtil.extractArray(mapper, text);
        if (arr == null || !arr.isArray()) return 0;
        int n = 0;
        for (JsonNode item : arr) {
            if (!item.hasNonNull("question")) continue;
            try {
                Sse.send(em, "item", toView(save(item, resumeId)));
                n++;
            } catch (Exception ignored) {
            }
        }
        return n;
    }

    private Question save(JsonNode n, Long resumeId) {
        Question q = new Question();
        q.setResumeId(resumeId);
        q.setTopic(n.path("topic").asText("其他"));
        q.setPoint(n.path("point").asText(""));
        q.setQuestion(n.path("question").asText());
        q.setAnswer(n.path("answer").asText(""));
        String d = n.path("difficulty").asText("进阶");
        q.setDifficulty(List.of("基础", "进阶", "深入").contains(d) ? d : "进阶");
        q.setMastered(false);
        return questionRepository.save(q);
    }

    private QuestionView toView(Question q) {
        return new QuestionView(q.getId(), q.getResumeId(), q.getTopic(), q.getPoint(), q.getQuestion(),
                q.getAnswer(), q.getDifficulty(), q.getMastered(), q.getCreatedAt());
    }

    /** 预留：批量删除某份简历的题目 */
    public int deleteByResume(Long resumeId) {
        List<Question> rows = new ArrayList<>(questionRepository.findByResumeIdOrderByCreatedAtDesc(resumeId));
        questionRepository.deleteAll(rows);
        return rows.size();
    }
}
