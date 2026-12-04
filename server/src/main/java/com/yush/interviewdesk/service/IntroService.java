package com.yush.interviewdesk.service;

import com.yush.interviewdesk.dto.IntroGenRequest;
import com.yush.interviewdesk.dto.IntroView;
import com.yush.interviewdesk.entity.Introduction;
import com.yush.interviewdesk.entity.Resume;
import com.yush.interviewdesk.repo.IntroductionRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@Service
public class IntroService {

    private static final String SYSTEM = """
            你是专业的求职辅导导师。请基于候选人简历，按指定场景、风格、时长和重点，写一段可以直接口述的自我介绍。
            要求：
            1. 内容必须来自简历，不要编造经历、公司、数据；
            2. 结构清晰：打招呼 → 背景与年限 → 核心优势/代表项目 → 求职动机与期待；
            3. 语句自然口语化，适合直接念出来，不要 markdown、不要小标题、不要解释；
            4. 字数匹配时长：30秒≈120字，1分钟≈250字，2分钟≈500字，3分钟≈750字。
            """;

    private final IntroductionRepository introductionRepository;
    private final ResumeService resumeService;
    private final AiService aiService;

    public IntroService(IntroductionRepository introductionRepository, ResumeService resumeService,
                        AiService aiService) {
        this.introductionRepository = introductionRepository;
        this.resumeService = resumeService;
        this.aiService = aiService;
    }

    public List<IntroView> list(Long resumeId) {
        List<Introduction> rows = resumeId == null
                ? introductionRepository.findAllByOrderByCreatedAtDesc()
                : introductionRepository.findByResumeIdOrderByCreatedAtDesc(resumeId);
        return rows.stream().map(this::toView).toList();
    }

    public void delete(Long id) {
        introductionRepository.deleteById(id);
    }

    private static final Map<String, String> SCENE_DESC = Map.of(
            "初面", "HR 初面：重点在稳定性、求职动机、沟通表达与基本匹配度，避免过多技术细节",
            "群面", "群面/无领导小组：突出团队协作、角色定位、倾听与推动共识的能力，语气自信不抢话",
            "技术面", "技术面：突出技术栈深度、代表项目里的难点与量化结果，说清「我做了什么、怎么做的、结果如何」",
            "终面", "终面/总监面：突出业务理解、长期规划、与团队/公司方向的契合，少说技术细节多说价值判断"
    );

    /**
     * 流式生成自我介绍：token 直接打字机输出，结束后落库。
     */
    public SseEmitter generate(IntroGenRequest req) {
        if (req.resumeId() == null) throw new IllegalArgumentException("请先导入并选择一份简历");
        Resume resume = resumeService.getEntity(req.resumeId());
        String scene = blankTo(req.scene(), "技术面");
        String style = blankTo(req.style(), "专业稳重");
        String duration = blankTo(req.duration(), "1分钟");
        String focus = blankTo(req.focus(), "综合能力");

        String user = "候选人信息：\n" + resumeService.contextOf(resume)
                + "\n\n场景：" + scene + "（" + SCENE_DESC.getOrDefault(scene, "") + "）"
                + "\n风格：" + style
                + "\n时长：" + duration
                + "\n重点突出：" + focus;

        SseEmitter em = Sse.emitter();
        Sse.send(em, "meta", Map.of("scene", scene, "style", style, "duration", duration, "focus", focus));

        StringBuilder sb = new StringBuilder();
        Long resumeId = resume.getId();
        aiService.stream(SYSTEM, user, 0.7).subscribe(
                token -> {
                    sb.append(token);
                    Sse.send(em, "token", Map.of("text", token));
                },
                err -> Sse.error(em, AiService.describe(err)),
                () -> {
                    try {
                        String content = sb.toString().trim();
                        if (content.isEmpty()) {
                            Sse.error(em, "模型没有返回内容，请重试");
                            return;
                        }
                        Introduction intro = new Introduction();
                        intro.setResumeId(resumeId);
                        intro.setScene(scene);
                        intro.setStyle(style);
                        intro.setDuration(duration);
                        intro.setFocusArea(focus);
                        intro.setContent(content);
                        Introduction saved = introductionRepository.save(intro);
                        Sse.send(em, "done", toView(saved));
                        em.complete();
                    } catch (Exception e) {
                        Sse.error(em, "保存失败：" + e.getMessage());
                    }
                });
        return em;
    }

    private static String blankTo(String v, String def) {
        return v == null || v.isBlank() ? def : v.trim();
    }

    private IntroView toView(Introduction i) {
        return new IntroView(i.getId(), i.getResumeId(), i.getScene(), i.getStyle(), i.getDuration(),
                i.getFocusArea(), i.getContent(), i.getCreatedAt());
    }
}
