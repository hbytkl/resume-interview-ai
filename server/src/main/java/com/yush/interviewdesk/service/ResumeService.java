package com.yush.interviewdesk.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.yush.interviewdesk.dto.AnalyzeRequest;
import com.yush.interviewdesk.dto.ResumeView;
import com.yush.interviewdesk.entity.Resume;
import com.yush.interviewdesk.repo.IntroductionRepository;
import com.yush.interviewdesk.repo.QuestionRepository;
import com.yush.interviewdesk.repo.ResumeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ResumeService {

    private static final String SYSTEM = """
            你是资深技术招聘专家。请从简历文本中提取结构化信息，只输出一个 JSON 对象。
            要求：
            1. 不要输出 markdown 代码块，不要任何解释文字；
            2. 严格使用字段：name(姓名), target_role(目标岗位), years(工作年限), skills(技能字符串数组),
               projects(数组，每项 {name, desc, tech}), education(教育背景), highlights(核心亮点字符串数组),
               summary(一句话人物画像，40字以内)；
            3. 无法识别的字段用空字符串或空数组，绝对不要编造简历里没有的内容。
            """;

    private final ResumeRepository resumeRepository;
    private final QuestionRepository questionRepository;
    private final IntroductionRepository introductionRepository;
    private final AiService aiService;
    private final ObjectMapper mapper;

    public ResumeService(ResumeRepository resumeRepository,
                         QuestionRepository questionRepository,
                         IntroductionRepository introductionRepository,
                         AiService aiService,
                         ObjectMapper mapper) {
        this.resumeRepository = resumeRepository;
        this.questionRepository = questionRepository;
        this.introductionRepository = introductionRepository;
        this.aiService = aiService;
        this.mapper = mapper;
    }

    public List<ResumeView> list() {
        return resumeRepository.findAllByOrderByCreatedAtDesc().stream().map(this::toView).toList();
    }

    public ResumeView get(Long id) {
        return toView(getEntity(id));
    }

    public Resume getEntity(Long id) {
        return resumeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在，请重新导入"));
    }

    @Transactional
    public void delete(Long id) {
        questionRepository.deleteByResumeId(id);
        introductionRepository.deleteByResumeId(id);
        resumeRepository.deleteById(id);
    }

    /**
     * 流式识别简历：先落库原文（AI 失败也不丢），再逐 token 推给前端，最后解析 JSON 保存。
     */
    public SseEmitter analyze(AnalyzeRequest req) {
        String text = req.text() == null ? "" : req.text().trim();
        if (text.length() < 20) {
            throw new IllegalArgumentException("简历内容太短，请粘贴更多内容或重新上传文件");
        }
        Resume resume = new Resume();
        resume.setTitle(title(req));
        resume.setSourceType(req.sourceType() == null ? "text" : req.sourceType());
        resume.setFileName(req.fileName());
        resume.setRawText(text);
        resume.setCharCount(text.length());
        resume = resumeRepository.save(resume);

        SseEmitter em = Sse.emitter();
        Sse.send(em, "meta", Map.of("resumeId", resume.getId(), "title", resume.getTitle()));

        StringBuilder sb = new StringBuilder();
        Long resumeId = resume.getId();
        aiService.stream(SYSTEM, "请解析这份简历：\n\n" + text, 0.2).subscribe(
                token -> {
                    sb.append(token);
                    Sse.send(em, "token", Map.of("text", token));
                },
                err -> Sse.error(em, AiService.describe(err)),
                () -> {
                    try {
                        JsonNode node = JsonUtil.extractObject(mapper, sb.toString());
                        Map<String, Object> payload = new LinkedHashMap<>();
                        payload.put("resumeId", resumeId);
                        payload.put("parsed", node);

                        Resume saved = resumeRepository.findById(resumeId).orElseThrow();
                        saved.setParsedJson(node.toString());
                        String parsedTitle = node.path("name").asText("");
                        if (!parsedTitle.isBlank() && (saved.getTitle() == null || saved.getTitle().startsWith("简历 "))) {
                            saved.setTitle(parsedTitle + " · " + node.path("target_role").asText("简历"));
                        }
                        resumeRepository.save(saved);
                        payload.put("title", saved.getTitle());
                        Sse.send(em, "done", payload);
                        em.complete();
                    } catch (Exception e) {
                        Sse.error(em, "识别结果解析失败：" + e.getMessage());
                    }
                });
        return em;
    }

    /** 把结构化简历压成一段给模型看的上下文 */
    public String contextOf(Resume resume) {
        JsonNode p = null;
        try {
            if (resume.getParsedJson() != null) p = mapper.readTree(resume.getParsedJson());
        } catch (Exception ignored) {
        }
        StringBuilder sb = new StringBuilder();
        if (p != null) {
            sb.append("姓名：").append(p.path("name").asText("未提供")).append('\n');
            sb.append("目标岗位：").append(p.path("target_role").asText("未提供")).append('\n');
            sb.append("工作年限：").append(p.path("years").asText("未提供")).append('\n');
            List<String> skills = new ArrayList<>();
            p.path("skills").forEach(n -> skills.add(n.asText()));
            sb.append("技能栈：").append(skills.isEmpty() ? "未提供" : String.join("、", skills)).append('\n');
            sb.append("项目经历：");
            JsonNode projects = p.path("projects");
            if (projects.isArray() && !projects.isEmpty()) {
                List<String> items = new ArrayList<>();
                projects.forEach(pr -> items.add(
                        pr.path("name").asText("项目") + "（" + pr.path("tech").asText("") + "）" + pr.path("desc").asText("")));
                sb.append(String.join("；", items));
            } else {
                sb.append("未提供");
            }
            sb.append('\n');
            sb.append("教育背景：").append(p.path("education").asText("未提供")).append('\n');
            List<String> highlights = new ArrayList<>();
            p.path("highlights").forEach(n -> highlights.add(n.asText()));
            sb.append("核心亮点：").append(highlights.isEmpty() ? "未提供" : String.join("；", highlights)).append('\n');
        }
        String raw = resume.getRawText() == null ? "" : resume.getRawText();
        if (raw.length() > 1800) raw = raw.substring(0, 1800) + "…";
        sb.append("简历原文摘录：\n").append(raw);
        return sb.toString();
    }

    private String title(AnalyzeRequest req) {
        if (req.title() != null && !req.title().isBlank()) return req.title().trim();
        if (req.fileName() != null && !req.fileName().isBlank()) {
            String n = req.fileName();
            return n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n;
        }
        return "简历 " + java.time.LocalDate.now();
    }

    private ResumeView toView(Resume r) {
        Object parsed = null;
        try {
            if (r.getParsedJson() != null) parsed = mapper.readTree(r.getParsedJson());
        } catch (Exception ignored) {
        }
        String raw = r.getRawText() == null ? "" : r.getRawText().replaceAll("\\s+", " ");
        String preview = raw.length() > 110 ? raw.substring(0, 110) + "…" : raw;
        return new ResumeView(r.getId(), r.getTitle(), r.getSourceType(), r.getFileName(),
                parsed, r.getCharCount(), r.getCreatedAt(), preview);
    }
}
