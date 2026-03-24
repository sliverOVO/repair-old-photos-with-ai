package com.graduation.photoai.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class PythonInferenceService {
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${app.inference.base-url:http://127.0.0.1:8001}")
    private String baseUrl;

    public String runPipeline(String imagePath, List<String> modules) {
        try {
            byte[] fileBytes = Files.readAllBytes(Path.of(imagePath));

            ByteArrayResource resource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return Path.of(imagePath).getFileName().toString();
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("image", resource);
            body.add("modules", String.join(",", modules));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.exchange(
                    baseUrl + "/pipeline",
                    HttpMethod.POST,
                    requestEntity,
                    Map.class
            );
            Object path = response.getBody() == null ? null : response.getBody().get("resultPath");
            if (path == null) {
                throw new IllegalStateException("Inference service returned empty resultPath");
            }
            return path.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Inference service call failed: " + ex.getMessage(), ex);
        }
    }

    public List<String> analyzeIssues(String imagePath) {
        try {
            byte[] fileBytes = Files.readAllBytes(Path.of(imagePath));
            ByteArrayResource resource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return Path.of(imagePath).getFileName().toString();
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("image", resource);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.exchange(
                    baseUrl + "/analyze",
                    HttpMethod.POST,
                    requestEntity,
                    Map.class
            );
            Object issuesObj = response.getBody() == null ? null : response.getBody().get("issues");
            if (issuesObj instanceof List<?> list) {
                return list.stream().map(String::valueOf).toList();
            }
            return Collections.emptyList();
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    public String runGuidedEdit(String imagePath, String suggestion) {
        try {
            byte[] fileBytes = Files.readAllBytes(Path.of(imagePath));
            ByteArrayResource resource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return Path.of(imagePath).getFileName().toString();
                }
            };

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("image", resource);
            body.add("suggestion", suggestion == null ? "" : suggestion);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.exchange(
                    baseUrl + "/guided-edit",
                    HttpMethod.POST,
                    requestEntity,
                    Map.class
            );
            Object path = response.getBody() == null ? null : response.getBody().get("resultPath");
            if (path == null) {
                throw new IllegalStateException("Guided edit returned empty resultPath");
            }
            return path.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Guided edit failed: " + ex.getMessage(), ex);
        }
    }
}
