package com.wastelink.pdf;

import com.lowagie.text.Font;
import com.lowagie.text.pdf.BaseFont;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** PDF 中文字体。字体文件需在服务器上安装（Dockerfile 已装文泉驿正黑） */
@Component
public class PdfFonts {
    private static final List<String> FALLBACKS = List.of(
            "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc,0",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc,2",
            "/usr/share/fonts/noto-cjk/NotoSansCJK-Regular.ttc,2");

    private final String configured;
    private volatile BaseFont base;

    public PdfFonts(@Value("${wastelink.pdf.font:}") String configured) {
        this.configured = configured;
    }

    public BaseFont base() {
        if (base == null) {
            synchronized (this) {
                if (base == null) {
                    base = load();
                }
            }
        }
        return base;
    }

    public Font font(float size, int style) {
        return new Font(base(), size, style);
    }

    private BaseFont load() {
        List<String> tries = new ArrayList<>();
        if (configured != null && !configured.isBlank()) {
            tries.add(configured.trim());
        }
        String windows = System.getenv("WINDIR");
        if (windows != null && !windows.isBlank()) {
            tries.add(new File(windows, "Fonts/simsun.ttc").getPath() + ",0");
            tries.add(new File(windows, "Fonts/msyh.ttc").getPath() + ",0");
        }
        tries.addAll(FALLBACKS);
        for (String f : tries) {
            String path = f.contains(",") ? f.substring(0, f.lastIndexOf(',')) : f;
            if (!new File(path).isFile()) {
                continue;
            }
            try {
                return BaseFont.createFont(f, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
            } catch (Exception ignored) {
                // 试下一个
            }
        }
        throw new IllegalStateException("服务器没有可用的中文字体，无法导出 PDF。请安装 fonts-wqy-zenhei 或设置 PDF_FONT");
    }
}
