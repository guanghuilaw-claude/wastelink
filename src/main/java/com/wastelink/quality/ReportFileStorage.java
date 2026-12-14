package com.wastelink.quality;

import com.wastelink.common.BizException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 检测报告文件存本地目录（一期）。文件名用 UUID，原始文件名只存数据库。 */
@Component
public class ReportFileStorage {
    private static final Set<String> ALLOWED = Set.of("pdf", "jpg", "jpeg", "png");
    private final Path root;

    public ReportFileStorage(StorageProperties props) {
        this.root = Path.of(props.reportDir()).toAbsolutePath().normalize();
    }

    /** 返回相对路径 */
    public String save(MultipartFile file) {
        String ext = extension(file.getOriginalFilename());
        if (!ALLOWED.contains(ext)) {
            throw BizException.badRequest("检测报告只支持 PDF、JPG、PNG 文件");
        }
        String rel = LocalDate.now() + "/" + UUID.randomUUID() + "." + ext;
        Path target = root.resolve(rel).normalize();
        try {
            Files.createDirectories(target.getParent());
            try (var in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("保存检测报告文件失败", e);
        }
        return rel;
    }

    public Path resolve(String rel) {
        Path p = root.resolve(rel).normalize();
        if (!p.startsWith(root) || !Files.isRegularFile(p)) {
            throw BizException.notFound("报告文件");
        }
        return p;
    }

    static String extension(String name) {
        if (name == null || !name.contains(".")) {
            return "";
        }
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
