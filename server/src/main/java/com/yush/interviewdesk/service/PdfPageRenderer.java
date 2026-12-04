package com.yush.interviewdesk.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 把 PDF 每页渲染成 JPEG，供视觉模型做 OCR。
 * 中文简历在 200 DPI 下已足够清晰；超过 max-side 会等比缩小以控制请求体积。
 */
@Service
public class PdfPageRenderer {

    private final int dpi;
    private final int maxPages;
    private final int maxSide;
    private final float jpegQuality = 0.9f;

    public PdfPageRenderer(@Value("${app.vision.dpi:200}") int dpi,
                           @Value("${app.vision.max-pages:5}") int maxPages,
                           @Value("${app.vision.max-side:2000}") int maxSide) {
        this.dpi = dpi;
        this.maxPages = maxPages;
        this.maxSide = maxSide;
    }

    /** 返回每页的 JPEG 字节；超过 maxPages 只取前几页 */
    public List<byte[]> render(byte[] pdfBytes) throws Exception {
        List<byte[]> pages = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            if (doc.isEncrypted()) {
                throw new IllegalArgumentException("这份 PDF 有密码保护，请先解除加密再上传");
            }
            PDFRenderer renderer = new PDFRenderer(doc);
            int total = Math.min(doc.getNumberOfPages(), maxPages);
            for (int i = 0; i < total; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                pages.add(toJpeg(fit(img)));
            }
        }
        return pages;
    }

    /** 单张图片（png/jpg 截图）直接转成 JPEG */
    public byte[] imageToJpeg(byte[] bytes) throws Exception {
        BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        if (img == null) {
            throw new IllegalArgumentException("这张图片读不出来，请换一张或改用 PDF / Word");
        }
        return toJpeg(fit(img));
    }

    private BufferedImage fit(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int longest = Math.max(w, h);
        if (longest <= maxSide) return src;
        double scale = (double) maxSide / longest;
        int nw = (int) Math.round(w * scale);
        int nh = (int) Math.round(h * scale);
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private byte[] toJpeg(BufferedImage img) throws Exception {
        BufferedImage rgb = img;
        if (rgb.getType() != BufferedImage.TYPE_INT_RGB) {
            BufferedImage tmp = new BufferedImage(rgb.getWidth(), rgb.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = tmp.createGraphics();
            g.drawImage(rgb, 0, 0, java.awt.Color.WHITE, null);
            g.dispose();
            rgb = tmp;
        }
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ByteArrayOutputStream fallback = new ByteArrayOutputStream();
            ImageIO.write(rgb, "jpg", fallback);
            return fallback.toByteArray();
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(jpegQuality);
            }
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }
}
