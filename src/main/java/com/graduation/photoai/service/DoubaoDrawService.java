package com.graduation.photoai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.graduation.photoai.entity.PhotoRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
public class DoubaoDrawService {
    public record DrawResult(String repairedPath, String source, String detail) {}

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FileStorageService fileStorageService;

    @Value("${app.ai.draw-url:https://ark.cn-beijing.volces.com/api/v3/responses}")
    private String drawUrl;

    @Value("${app.ai.draw-key:}")
    private String drawKey;

    @Value("${app.ai.draw-model:qwen-image-2.0-pro}")
    private String drawModel;

    public DoubaoDrawService(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    public DrawResult generateReferenceImage(PhotoRecord record) {
        if (record.getOriginalPath() == null || record.getOriginalPath().isBlank()) {
            throw new IllegalStateException("原图不存在，无法生成参考图");
        }

        if (drawKey == null || drawKey.isBlank()) {
            throw new IllegalStateException("未配置 APP_AI_DRAW_KEY，无法调用豆包生成修复图");
        }

        try {
            // Direct repair flow: no annotation stage.
            String finalResponse = callResponsesApi(
                    List.of(record.getOriginalPath()),
                    buildDirectRepairPrompt(record),
                    drawModel,
                    drawKey
            );
            JsonNode finalRoot = objectMapper.readTree(finalResponse);
            byte[] finalBytes = extractImageBytesFromResponse(finalRoot);
            if (finalBytes == null || finalBytes.length == 0) {
                throw new IllegalStateException("豆包未返回最终修复图");
            }
            String detail = "已完成直接修复（基于原图）";
            if (looksLikeAnnotationOutput(finalBytes)) {
                // If model still returns marker overlay, run one cleanup pass to force final clean image.
                String stageRawPath = fileStorageService.saveBytesAsResult(finalBytes, "ai_stage_raw", "png");
                String cleanupResponse = callResponsesApi(
                        List.of(record.getOriginalPath(), stageRawPath),
                        buildCleanupPrompt(record),
                        drawModel,
                        drawKey
                );
                JsonNode cleanupRoot = objectMapper.readTree(cleanupResponse);
                byte[] cleanupBytes = extractImageBytesFromResponse(cleanupRoot);
                if (cleanupBytes == null || cleanupBytes.length == 0) {
                    throw new IllegalStateException("豆包返回标注图，二次净化未返回可用图片");
                }
                if (looksLikeAnnotationOutput(cleanupBytes)) {
                    throw new IllegalStateException("豆包连续返回标注图，不是最终修复图，请更换模型或Endpoint");
                }
                finalBytes = cleanupBytes;
                detail = "已完成直接修复 + 去标注净化";
            }
            String repairedPath = fileStorageService.saveBytesAsResult(finalBytes, "ai_repaired", "png");
            return new DrawResult(repairedPath, "DOUBAO_CLOUD", detail);
        } catch (HttpStatusCodeException ex) {
            String responseBody = ex.getResponseBodyAsString();
            String detail = "HTTP " + ex.getStatusCode().value() + " - " + responseBody;
            if (responseBody != null && responseBody.contains("ModelNotOpen")) {
                throw new IllegalStateException(
                        "豆包模型未开通：请在火山方舟控制台开通模型 " + drawModel
                                + "，或将 app.ai.draw-model 改为你账号已开通的模型/Endpoint ID。", ex);
            }
            throw new IllegalStateException("豆包画图失败: " + detail, ex);
        } catch (IOException ex) {
            throw new IllegalStateException("解析画图接口响应失败: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            throw new IllegalStateException("豆包画图失败: " + ex.getMessage(), ex);
        }
    }

    private byte[] downloadBytes(String remoteUrl) throws IOException {
        try (InputStream in = new URL(remoteUrl).openStream()) {
            return in.readAllBytes();
        }
    }

    private String callResponsesApi(List<String> imagePaths, String prompt, String modelId, String bearerKey) throws IOException {
        List<String> dataUrls = imagePaths.stream()
                .map(path -> {
                    try {
                        byte[] imageBytes = Files.readAllBytes(Path.of(path));
                        String imageExt = detectImageExt(path);
                        return "data:image/" + imageExt + ";base64," + Base64.getEncoder().encodeToString(imageBytes);
                    } catch (IOException ex) {
                        throw new IllegalStateException("读取图片失败: " + path, ex);
                    }
                })
                .toList();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(Objects.requireNonNull(bearerKey));
        Map<String, Object> body;

        if (isDashscopeUrl(drawUrl)) {
            // DashScope multimodal-generation payload.
            List<Map<String, String>> content = new java.util.ArrayList<>();
            for (String dataUrl : dataUrls) {
                content.add(Map.of("image", dataUrl));
            }
            content.add(Map.of("text", prompt));
            body = Map.of(
                    "model", modelId,
                    "input", Map.of(
                            "messages", List.of(Map.of(
                                    "role", "user",
                                    "content", content
                            ))
                    ),
                    "parameters", Map.of("result_format", "message")
            );
        } else {
            // Ark responses payload.
            headers.set("ark-beta-image-process", "true");
            List<Map<String, String>> content = new java.util.ArrayList<>();
            for (String dataUrl : dataUrls) {
                content.add(Map.of("type", "input_image", "image_url", dataUrl));
            }
            content.add(Map.of("type", "input_text", "text", prompt));
            body = Map.of(
                    "model", modelId,
                    "tools", List.of(Map.of("type", "image_process")),
                    "input", List.of(Map.of(
                            "type", "message",
                            "role", "user",
                            "content", content
                    ))
            );
        }

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        return postWithRetry(entity, 3);
    }

    private boolean isDashscopeUrl(String url) {
        return url != null && url.contains("dashscope.aliyuncs.com");
    }

    private String postWithRetry(HttpEntity<Map<String, Object>> entity, int maxAttempts) {
        HttpStatusCodeException lastServerEx = null;
        for (int i = 1; i <= maxAttempts; i++) {
            try {
                String response = restTemplate.postForObject(Objects.requireNonNull(drawUrl), entity, String.class);
                if (response == null || response.isBlank()) {
                    throw new IllegalStateException("Responses接口响应为空");
                }
                return response;
            } catch (HttpStatusCodeException ex) {
                int code = ex.getStatusCode().value();
                if (code >= 500 && code <= 599) {
                    lastServerEx = ex;
                    if (i < maxAttempts) {
                        sleepSilently(350L * i);
                        continue;
                    }
                }
                throw ex;
            }
        }
        if (lastServerEx != null) {
            throw lastServerEx;
        }
        throw new IllegalStateException("Responses接口重试后仍失败");
    }

    private void sleepSilently(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private String detectImageExt(String originalPath) {
        String lower = originalPath.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "png";
        }
        if (lower.endsWith(".webp")) {
            return "webp";
        }
        if (lower.endsWith(".gif")) {
            return "gif";
        }
        return "jpeg";
    }

    private String stripDataUrlPrefix(String value) {
        int idx = value.indexOf("base64,");
        if (idx >= 0) {
            return value.substring(idx + "base64,".length());
        }
        return value;
    }

    private byte[] extractImageBytesFromResponse(JsonNode root) throws IOException {
        // 1) Preferred explicit keys.
        String b64 = findFirstTextByKeys(root, "b64_json", "image_base64", "base64");
        if (b64 != null && !b64.isBlank()) {
            return Base64.getDecoder().decode(stripDataUrlPrefix(b64));
        }

        String url = findFirstTextByKeys(root, "image_url", "url");
        if (url != null && looksLikeUrl(url)) {
            return downloadBytes(url);
        }

        // 2) Fallback: recursively detect any text that looks like data-url/base64/url.
        String textCandidate = findFirstImageLikeText(root);
        if (textCandidate == null || textCandidate.isBlank()) {
            return null;
        }
        if (looksLikeUrl(textCandidate)) {
            return downloadBytes(textCandidate);
        }
        return Base64.getDecoder().decode(stripDataUrlPrefix(textCandidate));
    }

    private String findFirstTextByKeys(JsonNode node, String... keys) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            for (String key : keys) {
                JsonNode value = node.get(key);
                if (value != null && value.isTextual() && !value.asText().isBlank()) {
                    return value.asText();
                }
            }
            var it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                String found = findFirstTextByKeys(entry.getValue(), keys);
                if (found != null && !found.isBlank()) {
                    return found;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                String found = findFirstTextByKeys(item, keys);
                if (found != null && !found.isBlank()) {
                    return found;
                }
            }
        }
        return null;
    }

    private String findFirstImageLikeText(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            String t = node.asText();
            if (t == null || t.isBlank()) {
                return null;
            }
            if (t.startsWith("data:image/")) {
                return t;
            }
            if (looksLikeUrl(t)) {
                return t;
            }
            String stripped = stripDataUrlPrefix(t);
            // Heuristic: long base64-like payload
            if (stripped.length() > 200 && stripped.matches("^[A-Za-z0-9+/=\\r\\n]+$")) {
                return stripped;
            }
            return null;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                String found = findFirstImageLikeText(item);
                if (found != null && !found.isBlank()) {
                    return found;
                }
            }
            return null;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                String found = findFirstImageLikeText(entry.getValue());
                if (found != null && !found.isBlank()) {
                    return found;
                }
            }
        }
        return null;
    }

    private boolean looksLikeUrl(String value) {
        return value.startsWith("http://") || value.startsWith("https://");
    }

    private boolean looksLikeAnnotationOutput(byte[] bytes) {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
            if (img == null) {
                return false;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= 0 || h <= 0) {
                return false;
            }
            long blueCount = 0;
            long sampleCount = 0;
            int step = Math.max(1, Math.min(w, h) / 220);
            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    int rgb = img.getRGB(x, y);
                    int r = (rgb >> 16) & 0xFF;
                    int g = (rgb >> 8) & 0xFF;
                    int b = rgb & 0xFF;
                    sampleCount++;
                    // Typical marker blue points: strong blue, weak red.
                    if (b > 170 && r < 90 && g < 130) {
                        blueCount++;
                    }
                }
            }
            if (sampleCount == 0) {
                return false;
            }
            double ratio = blueCount * 1.0 / sampleCount;
            // Marker overlays usually produce a noticeable cluster of vivid blue pixels.
            return ratio > 0.0025;
        } catch (Exception ignore) {
            return false;
        }
    }
    private String buildDirectRepairPrompt(PhotoRecord record) {
        return "你将收到一张原图，请直接完成修复并输出最终修复图。"
                + "硬性要求: 必须基于原图编辑，不得改变人物身份、五官、构图和背景；"
                + "仅修复原图中已有的划痕、褶皱、白斑、污点等问题，不新增不存在的内容；"
                + "输出必须是最终修复图，不要返回蓝点、框选、文字说明或任何标注。"
                + buildModuleConstraints(
                record.getAppliedModules() == null ? "" : record.getAppliedModules(),
                normalizeSuggestion(record.getAiSuggestion())
        );
    }

    private String buildCleanupPrompt(PhotoRecord record) {
        return "你将收到两张图：原图、上一轮结果。"
                + "请以原图为基准修复缺陷，并清除上一轮结果中的所有蓝点/框线/标注层。"
                + "仅输出最终干净修复图，不要任何文字、水印、交互标记、分析叠层。"
                + buildModuleConstraints(
                record.getAppliedModules() == null ? "" : record.getAppliedModules(),
                normalizeSuggestion(record.getAiSuggestion())
        );
    }

    private String normalizeSuggestion(String raw) {
        if (raw == null || raw.isBlank()) {
            return "建议流程：全局修复、画质增强、色彩处理。";
        }
        String s = raw.replace("\n", " ").replace("\r", " ").trim();
        if (s.length() > 600) {
            s = s.substring(0, 600);
        }
        return s;
    }

    private String buildModuleConstraints(String appliedModules, String suggestion) {
        String text = (appliedModules + " " + suggestion).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(" 结合模块要求: ");

        if (containsAny(text, "global_fix", "全局修复", "划痕", "破损", "缺损")) {
            sb.append("优先修复划痕破损区域并保持边缘自然；");
        }
        if (containsAny(text, "quality_enhance", "画质增强", "超分", "清晰", "模糊")) {
            sb.append("明显提升清晰度，减少模糊但避免过锐化；");
        }
        if (containsAny(text, "colorize", "色彩处理", "上色", "色彩", "颜色")) {
            sb.append("做自然上色和肤色还原，避免偏色；");
        }

        if (sb.toString().endsWith("结合模块要求: ")) {
            sb.append("执行全局修复、画质增强、色彩处理。");
        }
        return sb.toString();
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
