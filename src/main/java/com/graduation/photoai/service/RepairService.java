package com.graduation.photoai.service;

import com.graduation.photoai.entity.AppUser;
import com.graduation.photoai.entity.PhotoRecord;
import com.graduation.photoai.enums.RepairStatus;
import com.graduation.photoai.repository.PhotoRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class RepairService {
    private final PhotoRecordRepository photoRecordRepository;
    private final FileStorageService fileStorageService;
    private final DoubaoAiService doubaoAiService;
    private final PythonInferenceService pythonInferenceService;

    public RepairService(PhotoRecordRepository photoRecordRepository,
                         FileStorageService fileStorageService,
                         DoubaoAiService doubaoAiService,
                         PythonInferenceService pythonInferenceService) {
        this.photoRecordRepository = photoRecordRepository;
        this.fileStorageService = fileStorageService;
        this.doubaoAiService = doubaoAiService;
        this.pythonInferenceService = pythonInferenceService;
    }

    public PhotoRecord uploadAndAnalyze(AppUser user, MultipartFile file) throws IOException {
        String originalPath = fileStorageService.storeOriginal(file);
        PhotoRecord record = new PhotoRecord();
        record.setUser(user);
        record.setOriginalFilename(file.getOriginalFilename());
        record.setOriginalPath(originalPath);
        record.setStatus(RepairStatus.UPLOADED);

        List<String> issues = pythonInferenceService.analyzeIssues(originalPath);
        String suggestion = doubaoAiService.generateSuggestion(file.getOriginalFilename(), issues);
        record.setAiSuggestion(suggestion);
        record.setStatus(RepairStatus.ANALYZED);
        return photoRecordRepository.save(record);
    }

    public PhotoRecord executeRepair(Long recordId, List<String> modules) throws IOException {
        PhotoRecord record = photoRecordRepository.findById(recordId)
                .orElseThrow(() -> new IllegalArgumentException("Record not found"));
        record.setStatus(RepairStatus.PROCESSING);

        try {
            List<String> selectedModules = (modules == null || modules.isEmpty())
                    ? recommendModules(record.getAiSuggestion())
                    : modules;
            String inferPath = pythonInferenceService.runPipeline(record.getOriginalPath(), selectedModules);
            String repairedPath = fileStorageService.copyAsResult(inferPath);
        record.setRepairedPath(repairedPath);
            record.setAppliedModules(String.join(",", selectedModules));
        record.setStatus(RepairStatus.COMPLETED);
        record.setCompletedAt(LocalDateTime.now());
        return photoRecordRepository.save(record);
        } catch (Exception ex) {
            record.setStatus(RepairStatus.FAILED);
            record.setAiSuggestion((record.getAiSuggestion() == null ? "" : record.getAiSuggestion() + "\n")
                    + "\u4FEE\u590D\u5931\u8D25\uFF1A" + ex.getMessage());
            return photoRecordRepository.save(record);
        }
    }

    public List<PhotoRecord> userHistory(Long userId) {
        return photoRecordRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public PhotoRecord getRecord(Long id) {
        return photoRecordRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Record not found"));
    }

    public PhotoRecord save(PhotoRecord record) {
        return photoRecordRepository.save(record);
    }

    public List<String> recommendModules(String suggestion) {
        List<String> modules = new ArrayList<>();
        String text = suggestion == null ? "" : suggestion.toLowerCase(Locale.ROOT);

        if (containsAny(text, "划痕", "破损", "缺损", "scratch", "damage")) {
            modules.add("GLOBAL_FIX");
        }
        if (containsAny(text, "模糊", "清晰", "超分", "画质", "blur", "super-resolution", "quality")) {
            modules.add("QUALITY_ENHANCE");
        }
        if (containsAny(text, "色彩", "上色", "颜色", "color", "colour", "colorization")) {
            modules.add("COLORIZE");
        }
        if (modules.isEmpty()) {
            modules = List.of("GLOBAL_FIX", "QUALITY_ENHANCE", "COLORIZE");
        }
        return modules;
    }

    private boolean containsAny(String text, String... keys) {
        for (String key : keys) {
            if (text.contains(key.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
