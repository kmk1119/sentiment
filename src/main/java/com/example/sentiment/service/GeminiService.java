package com.example.sentiment.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class GeminiService {

    @Value("${gemini.api.key}")
    private String apiKey;

    public Double analyzeSentimentScore(String newsTitle) {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey;
        
        RestTemplate restTemplate = new RestTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        
        String prompt = "경제 뉴스 제목이 주식 시장에 미칠 영향을 -1.0부터 1.0 사이의 실수로만 평가해줘. 설명 없이 오직 숫자만 출력할 것. 뉴스: " + newsTitle;
        
        String requestBody = "{\"contents\": [{\"parts\":[{\"text\": \"" + prompt + "\"}]}]}";
        HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
        
        try {
            String jsonResponse = restTemplate.postForObject(url, request, String.class);
            
            ObjectMapper mapper = new ObjectMapper();
            JsonNode rootNode = mapper.readTree(jsonResponse);
            String textResult = rootNode.path("candidates").get(0)
                                        .path("content").path("parts").get(0)
                                        .path("text").asText().trim();
            
            // 💡 정규식(Regex)을 이용해 텍스트 속에서 소수점 숫자(-1.0 ~ 1.0 형태)만 기가 막히게 찾아냅니다!
            Pattern pattern = Pattern.compile("-?\\d+(\\.\\d+)?");
            Matcher matcher = pattern.matcher(textResult);
            
            if (matcher.find()) {
                return Double.parseDouble(matcher.group());
            }
            
            return null; // 숫자를 못 찾았을 경우 0.0이 아니라 null 반환!
            
        } catch (Exception e) {
            return null; // 에러 발생 시 null 반환하여 통계 오염 방지
        }
    }
}