package com.graduation.photoai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Service
public class FileStorageService {
    private final Path uploadDir;
    private final Path resultDir;

    public FileStorageService(@Value("${app.storage.upload-dir}") String uploadDir,
                              @Value("${app.storage.result-dir}") String resultDir) throws IOException {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.resultDir = Paths.get(resultDir).toAbsolutePath().normalize();
        Files.createDirectories(this.uploadDir);
        Files.createDirectories(this.resultDir);
    }

    public String storeOriginal(MultipartFile file) throws IOException {
        String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
        String filename = UUID.randomUUID() + (ext == null ? "" : "." + ext);
        Path target = uploadDir.resolve(filename);
        Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        return target.toString();
    }

    public String copyAsResult(String originalPath) throws IOException {
        Path source = Paths.get(originalPath);
        String filename = "repaired_" + source.getFileName();
        Path target = resultDir.resolve(filename);
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        return target.toString();
    }

    public String saveBytesAsResult(byte[] bytes, String prefix, String extension) throws IOException {
        String safeExt = (extension == null || extension.isBlank()) ? "png" : extension.replace(".", "");
        String filename = prefix + "_" + UUID.randomUUID() + "." + safeExt;
        Path target = resultDir.resolve(filename);
        Files.write(target, bytes);
        return target.toString();
    }

    public Resource loadAsResource(String path) throws MalformedURLException {
        Path file = Paths.get(path).normalize();
        return new UrlResource(file.toUri());
    }
}
