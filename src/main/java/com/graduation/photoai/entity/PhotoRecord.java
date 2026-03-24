package com.graduation.photoai.entity;

import com.graduation.photoai.enums.RepairStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "photo_record")
public class PhotoRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(nullable = false, length = 255)
    private String originalFilename;

    @Column(nullable = false, length = 500)
    private String originalPath;

    @Column(length = 500)
    private String repairedPath;

    @Column(length = 500)
    private String aiReferencePath;

    @Column(columnDefinition = "TEXT")
    private String aiSuggestion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RepairStatus status;

    @Column(columnDefinition = "TEXT")
    private String appliedModules;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column
    private LocalDateTime completedAt;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
    }

    @Transient
    public String getDisplaySuggestion() {
        if (aiSuggestion == null) {
            return "";
        }
        String s = aiSuggestion;
        s = s.replace("Detected scratches and blur. Suggested flow: 1) global repair 2) quality enhancement 3) color enhancement.",
                "检测到可能存在划痕与模糊，建议流程：1）全局修复 2）画质增强 3）色彩处理。");
        s = s.replace("Repair failed:", "修复失败：");
        s = s.replace("Inference service call failed:", "推理服务调用失败：");
        s = s.replace("DEEPFILL_SCRIPT not configured or not found", "DeepFillv2 脚本未配置或路径无效");
        return s;
    }
}
