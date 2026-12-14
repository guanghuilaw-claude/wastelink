package com.wastelink.common;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** 上传文件本地存储。存储路径为相对路径，便于迁移到对象存储。 */
@Component
public class FileStorage {

    /** 允许的检测报告格式。 */
    private static final Map<String, String> ALLOWED = Map.of(
            "pdf", "application/pdf",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png");

    private final Path root;

    public FileStorage(@Value("${wastelink.storage.dir}") String dir) throws IOException {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    public record Stored(String relativePath, String originalName, String contentType) {
    }

    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BusinessException.badRequest("请上传检测报告文件");
        }
        String original = baseName(file.getOriginalFilename());
        int dot = original.lastIndexOf('.');
        String ext = dot < 0 ? "" : original.substring(dot + 1).toLowerCase(Locale.ROOT);
        String contentType = ALLOWED.get(ext);
        if (contentType == null) {
            throw BusinessException.badRequest("检测报告只支持 PDF、JPG、PNG 格式");
        }
        LocalDate today = LocalDate.now();
        String rel = today.getYear() + "/" + String.format("%02d", today.getMonthValue()) + "/"
                + UUID.randomUUID() + "." + ext;
        Path target = resolve(rel);
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(target.getParent());
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("保存上传文件失败", e);
        }
        return new Stored(rel, original, contentType);
    }

    public Resource load(String relativePath) {
        Path p = resolve(relativePath);
        if (!Files.isRegularFile(p)) {
            throw BusinessException.notFound("文件");
        }
        return new PathResource(p);
    }

    /**
     * 取上传文件名的最后一段并去掉控制字符。不用 Path 解析：用户文件名（如中文）在非 UTF-8 系统编码下会解析失败。
     */
    static String baseName(String name) {
        if (name == null || name.isBlank()) {
            return "report";
        }
        String n = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1)
                .replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (n.length() > 200) {
            n = n.substring(n.length() - 200);
        }
        return n.isEmpty() ? "report" : n;
    }

    private Path resolve(String rel) {
        Path p = root.resolve(rel).normalize();
        if (!p.startsWith(root)) {
            throw BusinessException.badRequest("非法文件路径");
        }
        return p;
    }
}
