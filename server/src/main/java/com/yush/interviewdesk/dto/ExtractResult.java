package com.yush.interviewdesk.dto;

/** 文件解析结果（仅提取文本，不落库、不调模型） */
public record ExtractResult(String text, int chars, int pages, String fileName, String title,
                            String type, boolean needOcr) {

    /** 普通可提取文字的文件 */
    public static ExtractResult ofText(String text, int chars, int pages, String fileName, String title, String type) {
        return new ExtractResult(text, chars, pages, fileName, title, type, false);
    }

    /** 没有文字层，需要走视觉 OCR（图片型 PDF / 截图） */
    public static ExtractResult ofOcr(int pages, String fileName, String title, String type) {
        return new ExtractResult("", 0, pages, fileName, title, type, true);
    }
}
