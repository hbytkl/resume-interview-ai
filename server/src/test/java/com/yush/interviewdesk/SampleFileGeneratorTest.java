package com.yush.interviewdesk;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 生成两份中文样例简历（PDF / DOCX），用于验证后端解析链路，也可直接拿去页面里试。
 * 运行：mvn test -Dtest=SampleFileGeneratorTest
 * 产物：server/target/samples/
 */
class SampleFileGeneratorTest {

    private static final String[] LINES = {
            "顾宇峰  男  1999.05  苏州",
            "求职意向：Java 后端开发工程师",
            "教育背景：苏州工学院  软件工程  本科  2021.09-2025.06",
            "专业技能：熟悉 Java 基础、集合、多线程、JVM 内存模型；熟练 Spring Boot、Spring MVC、MyBatis；",
            "熟悉 MySQL 索引与事务、Redis 缓存；了解 RocketMQ、Docker、Git。",
            "实习经历：苏州优视科技  后端开发实习生  2024.07-2024.12",
            "负责客户正泰安能工单系统后端开发，使用 Spring Boot + MySQL，独立完成工单流转、权限校验模块，",
            "将核心接口 P99 从 600ms 优化到 180ms。",
            "项目经历：",
            "1. 优视 CMS 内容管理系统：负责直播管理模块，Spring Boot + MyBatis + Redis，",
            "实现直播间创建、状态流转、回放记录，支撑日均 5 万次访问。",
            "2. AI 简历面试通：Spring Boot 4 + Spring AI + MySQL + Vue3，接入大模型实现简历解析、",
            "技术面题目生成、多场景自我介绍，SSE 流式输出。",
            "自我评价：学习能力强，排查问题有耐心，了解分布式与高并发场景。"
    };

    @Test
    void generateSamples() throws Exception {
        Path dir = Paths.get("target", "samples");
        Files.createDirectories(dir);

        // ---- PDF ----
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDType0Font font = PDType0Font.load(doc, new File("C:/Windows/Fonts/simhei.ttf"));
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(font, 11);
                cs.setLeading(18f);
                cs.newLineAtOffset(50, 760);
                for (String line : LINES) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(dir.resolve("顾宇峰-Java后端-简历.pdf").toFile());
        }

        // ---- DOCX ----
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph title = doc.createParagraph();
            XWPFRun r = title.createRun();
            r.setBold(true);
            r.setFontSize(16);
            r.setText("顾宇峰 · Java 后端开发工程师");

            for (String line : LINES) {
                XWPFParagraph p = doc.createParagraph();
                p.createRun().setText(line);
            }

            // 表格形式的教育/技能区，验证表格文本也能被抽出来
            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("期望城市");
            table.getRow(0).getCell(1).setText("苏州 / 上海");
            table.getRow(1).getCell(0).setText("到岗时间");
            table.getRow(1).getCell(1).setText("随时");

            try (FileOutputStream out = new FileOutputStream(dir.resolve("顾宇峰-Java后端-简历.docx").toFile())) {
                doc.write(out);
            }
        }

        System.out.println("samples generated at: " + dir.toAbsolutePath());
    }
}
