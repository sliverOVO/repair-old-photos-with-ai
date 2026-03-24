package com.graduation.photoai.controller;

import com.graduation.photoai.entity.AppUser;
import com.graduation.photoai.entity.PhotoRecord;
import com.graduation.photoai.service.DoubaoDrawService;
import com.graduation.photoai.service.FileStorageService;
import com.graduation.photoai.service.RepairService;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

@Controller
public class RepairController {
    private final RepairService repairService;
    private final FileStorageService fileStorageService;
    private final DoubaoDrawService doubaoDrawService;

    public RepairController(RepairService repairService, FileStorageService fileStorageService, DoubaoDrawService doubaoDrawService) {
        this.repairService = repairService;
        this.fileStorageService = fileStorageService;
        this.doubaoDrawService = doubaoDrawService;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("defaultModules", List.of("GLOBAL_FIX", "QUALITY_ENHANCE", "COLORIZE"));
        return "dashboard";
    }

    @PostMapping("/repair/upload")
    public String upload(@RequestParam("file") MultipartFile file, HttpSession session, Model model) throws IOException {
        AppUser user = (AppUser) session.getAttribute("LOGIN_USER");
        PhotoRecord record = repairService.uploadAndAnalyze(user, file);
        model.addAttribute("record", record);
        model.addAttribute("recommendedModules", repairService.recommendModules(record.getAiSuggestion()));
        return "repair-confirm";
    }

    @PostMapping("/repair/execute/{id}")
    public String execute(@PathVariable Long id,
                          @RequestParam(value = "modules", required = false) String[] modules,
                          Model model) throws IOException {
        List<String> moduleList = modules == null ? List.of("GLOBAL_FIX", "QUALITY_ENHANCE", "COLORIZE") : Arrays.asList(modules);
        PhotoRecord record = repairService.executeRepair(id, moduleList);
        try {
            DoubaoDrawService.DrawResult aiResult = doubaoDrawService.generateReferenceImage(record);
            // Always use AI output as final repaired image for result page and download.
            record.setAiReferencePath(null);
            record.setRepairedPath(aiResult.repairedPath());
            repairService.save(record);
            model.addAttribute("drawMessage", "AI 修复已自动完成。说明：" + aiResult.detail());
        } catch (Exception ex) {
            // Do not display local repaired image when AI generation fails.
            record.setRepairedPath(null);
            repairService.save(record);
            model.addAttribute("drawMessage", "AI 自动修复失败: " + ex.getMessage());
        }
        record = repairService.getRecord(id);
        model.addAttribute("record", record);
        return "repair-result";
    }

    @PostMapping("/ai/draw/{id}")
    public String drawReference(@PathVariable Long id, Model model) {
        PhotoRecord record = repairService.getRecord(id);
        if (record.getAiSuggestion() == null || record.getAiSuggestion().isBlank()) {
            model.addAttribute("drawMessage", "请先完成“上传并获取AI建议”，再生成参考图。");
            model.addAttribute("record", record);
            return "repair-result";
        }
        try {
            DoubaoDrawService.DrawResult result = doubaoDrawService.generateReferenceImage(record);
            record.setAiReferencePath(null);
            record.setRepairedPath(result.repairedPath());
            repairService.save(record);
            model.addAttribute("drawMessage", "已直接生成最终修复图（无标注环节）。说明：" + result.detail());
        } catch (Exception ex) {
            model.addAttribute("drawMessage", "豆包修复失败: " + ex.getMessage());
        }
        model.addAttribute("record", repairService.getRecord(id));
        return "repair-result";
    }

    @GetMapping("/history")
    public String history(HttpSession session, Model model) {
        AppUser user = (AppUser) session.getAttribute("LOGIN_USER");
        model.addAttribute("records", repairService.userHistory(user.getId()));
        return "history";
    }

    @GetMapping("/download/{id}")
    public ResponseEntity<Resource> download(@PathVariable Long id) throws IOException {
        PhotoRecord record = repairService.getRecord(id);
        Resource resource = fileStorageService.loadAsResource(record.getRepairedPath());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }

    @GetMapping("/preview/{id}/{type}")
    public ResponseEntity<Resource> preview(@PathVariable Long id, @PathVariable String type) throws IOException {
        PhotoRecord record = repairService.getRecord(id);
        String path;
        if ("original".equalsIgnoreCase(type)) {
            path = record.getOriginalPath();
        } else if ("reference".equalsIgnoreCase(type)) {
            path = record.getAiReferencePath();
        } else {
            path = record.getRepairedPath();
        }
        if (path == null || path.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        Resource resource = fileStorageService.loadAsResource(path);
        String contentType = Files.probeContentType(Paths.get(path));
        MediaType mediaType = contentType == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(contentType);
        return ResponseEntity.ok().contentType(mediaType).body(resource);
    }
}
