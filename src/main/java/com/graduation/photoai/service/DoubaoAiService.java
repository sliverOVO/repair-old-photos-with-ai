package com.graduation.photoai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DoubaoAiService {
    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.ai.chat-url}")
    private String chatUrl;

    @Value("${app.ai.chat-key:}")
    private String chatKey;

    @Value("${app.ai.chat-model:doubao-seed-2-0-pro-260215}")
    private String chatModel;

    public String generateSuggestion(String filename) {
        return generateSuggestion(filename, List.of());
    }

    public String generateSuggestion(String filename, List<String> issues) {
        if (chatKey == null || chatKey.isBlank()) {
            if (issues != null && !issues.isEmpty()) {
                return "图片不足：" + String.join("；", issues) + "。建议修改：" + String.join("；", issues);
            }
            return "\u68C0\u6D4B\u5230\u53EF\u80FD\u5B58\u5728\u5212\u75D5\u4E0E\u6A21\u7CCA\uFF0C\u5EFA\u8BAE\u6D41\u7A0B\uFF1A1\uFF09\u5168\u5C40\u4FEE\u590D 2\uFF09\u753B\u8D28\u589E\u5F3A 3\uFF09\u8272\u5F69\u5904\u7406\u3002";
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(chatKey);

            Map<String, Object> body = new HashMap<>();
            body.put("model", chatModel);
            String issueText = (issues == null || issues.isEmpty()) ? "未提供图像分析结果" : String.join("；", issues);
            body.put("messages", new Object[]{
                    Map.of("role", "system", "content", "你是老照片修复评估专家。你必须只根据输入的图像问题描述输出结果。"
                            + "输出格式固定为：图片不足：...。建议修改：...。"),
                    Map.of("role", "user", "content", "图片文件名：" + filename + "。图像检测问题：" + issueText
                            + "。请严格按格式输出，不要加多余说明。")
            });

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.postForEntity(chatUrl, entity, String.class);
            String bodyStr = response.getBody();
            if (bodyStr == null || bodyStr.isBlank()) {
                return "\u5EFA\u8BAE\u670D\u52A1\u8FD4\u56DE\u4E3A\u7A7A\uFF0C\u5DF2\u4F7F\u7528\u9ED8\u8BA4\u5EFA\u8BAE\u3002";
            }
            JsonNode root = objectMapper.readTree(bodyStr);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return "\u8C46\u5305\u63A5\u53E3\u8FD4\u56DE\u5F02\u5E38\uFF08choices \u4E3A\u7A7A\uFF09\uFF0C\u8BF7\u68C0\u67E5 app.ai.chat-model \u662F\u5426\u4E3A Endpoint ID\u3002";
            }
            return choices.get(0).path("message").path("content").asText("\u5EFA\u8BAE\u751F\u6210\u5931\u8D25\uFF0C\u5DF2\u4F7F\u7528\u9ED8\u8BA4\u5EFA\u8BAE\u3002");
        } catch (HttpStatusCodeException ex) {
            return "\u8C46\u5305\u63A5\u53E3\u8C03\u7528\u5931\u8D25\uFF1AHTTP " + ex.getStatusCode().value()
                    + "\u3002\u8BF7\u68C0\u67E5 chat-key/chat-url/chat-model\uFF08\u5EFA\u8BAE\u4F7F\u7528 Endpoint ID\uFF09\u3002";
        } catch (Exception ex) {
            return "\u5EFA\u8BAE\u670D\u52A1\u6682\u4E0D\u53EF\u7528\uFF0C\u9ED8\u8BA4\u6267\u884C\u5168\u6D41\u7A0B\u4FEE\u590D\uFF08\u5168\u5C40\u4FEE\u590D\u3001\u753B\u8D28\u589E\u5F3A\u3001\u8272\u5F69\u5904\u7406\uFF09\u3002";
        }
    }
}
