package com.yush.interviewdesk.service;

import com.yush.interviewdesk.dto.ExtractResult;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 后端解析 PDF / Word / TXT —— 不依赖浏览器，扫描件会明确告知识别不到文字。
 */
@Service
public class FileTextExtractor {

    public ExtractResult extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件为空，请重新选择");
        }
        String rawName = file.getOriginalFilename() == null ? "resume" : file.getOriginalFilename();
        // 某些客户端会把中文文件名按本地编码传上来，解码后是无法还原的乱码（U+FFFD）
        boolean garbled = rawName.indexOf('\uFFFD') >= 0;
        String name = rawName;
        String displayName = garbled ? "" : rawName;
        String lower = name.toLowerCase();
        String ext = lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "";
        String baseTitle = garbled || !name.contains(".")
                ? ""
                : name.substring(0, name.lastIndexOf('.'));

        try {
            byte[] bytes = file.getBytes();
            return switch (ext) {
                case "pdf" -> fromPdf(bytes, displayName, baseTitle);
                case "docx" -> fromDocx(bytes, displayName, baseTitle);
                case "doc" -> throw new IllegalArgumentException(
                        "不支持老版 .doc 二进制格式，请在 Word 里「另存为 .docx」或导出 PDF 后再上传");
                case "txt", "md" -> fromText(bytes, displayName, baseTitle);
                // 截图直接走视觉识别
                case "png", "jpg", "jpeg", "webp", "bmp" -> ExtractResult.ofOcr(1, displayName, baseTitle, "image");
                default -> throw new IllegalArgumentException(
                        "暂不支持 ." + ext + " 格式，请上传 PDF / DOCX / TXT / 图片，或直接粘贴文本");
            };
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("文件解析失败：" + e.getMessage(), e);
        }
    }

    private ExtractResult fromPdf(byte[] bytes, String fileName, String title) throws Exception {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            if (doc.isEncrypted()) {
                throw new IllegalArgumentException("这份 PDF 有密码保护，请先解除加密再上传");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            String text = clean(stripper.getText(doc));
            int pages = doc.getNumberOfPages();
            if (text.length() < 30) {
                // 没有文字层（图片型 / 扫描件）→ 交给视觉模型 OCR，不直接报错
                return ExtractResult.ofOcr(pages, fileName, title, "image-pdf");
            }
            return ExtractResult.ofText(text, text.length(), pages, fileName, title, "pdf");
        }
    }

    private ExtractResult fromDocx(byte[] bytes, String fileName, String title) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(new java.io.ByteArrayInputStream(bytes))) {
            for (IBodyElement el : doc.getBodyElements()) {
                if (el instanceof XWPFParagraph p) {
                    appendLine(sb, p.getText());
                } else if (el instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        StringBuilder line = new StringBuilder();
                        for (XWPFTableCell cell : row.getTableCells()) {
                            String cellText = cell.getText();
                            if (cellText != null && !cellText.isBlank()) {
                                if (!line.isEmpty()) line.append(" | ");
                                line.append(cellText.replaceAll("\\s+", " ").trim());
                            }
                        }
                        appendLine(sb, line.toString());
                    }
                }
            }
        }
        String text = clean(sb.toString());
        if (text.length() < 20) {
            throw new IllegalArgumentException("没能从这份 Word 里提取到文字，请确认内容不是图片");
        }
        return ExtractResult.ofText(text, text.length(), 0, fileName, title, "docx");
    }

    private ExtractResult fromText(byte[] bytes, String fileName, String title) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.contains("\uFFFD")) {
            // UTF-8 解不出来，多半是 GBK 编码的旧文件
            text = new String(bytes, Charset.forName("GB18030"));
        }
        text = clean(text.replace("\uFEFF", ""));
        if (text.length() < 20) {
            throw new IllegalArgumentException("文本内容太少，无法分析");
        }
        return ExtractResult.ofText(text, text.length(), 0, fileName, title, "txt");
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (line == null || line.isBlank()) return;
        sb.append(line.trim()).append('\n');
    }

    private static String clean(String s) {
        if (s == null) return "";
        return s.replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
