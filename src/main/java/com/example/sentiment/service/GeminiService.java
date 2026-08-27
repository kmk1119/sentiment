package com.example.sentiment.service;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.example.sentiment.dto.AiBriefingResponseDto;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class GeminiService {

    @Value("${gemini.api.key}")
    private String apiKey;
    private AiBriefingResponseDto latestBriefing; // 최근 브리핑 결과를 저장할 필드

    public AiBriefingResponseDto getLatestBriefing() {
        return latestBriefing;
    }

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

    // 💡 새롭게 추가된 50개 기사 종합 브리핑 로직
    public void generateMarketBriefing(List<String> titles) {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey;
        
        RestTemplate restTemplate = new RestTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        
        // 제목들을 하나의 문자열로 결합
        String titlesString = String.join("\n", titles);
        
        String prompt = "다음은 오늘 수집된 실시간 경제 기사 제목들이야.\n" + titlesString + 
                "\n이 기사들을 바탕으로 현재 시장 심리를 분석해서 반드시 아래 JSON 형식으로만 답변해. 마크다운 기호(```json)나 다른 설명은 절대 넣지마." +
                "{\"summary\": \"시장 상황 3줄 요약 (핵심 키워드는 <strong>태그로 강조)\", \"pros\": [\"호재1\", \"호재2\"], \"cons\": [\"악재1\", \"악재2\"]}";
        
        // 줄바꿈 문자가 JSON을 깨뜨리지 않도록 이스케이프 처리
        String safePrompt = prompt.replace("\"", "\\\"").replace("\n", "\\n");
        String requestBody = "{\"contents\": [{\"parts\":[{\"text\": \"" + safePrompt + "\"}]}]}";
        HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
        
        try {
            String jsonResponse = restTemplate.postForObject(url, request, String.class);
            
            ObjectMapper mapper = new ObjectMapper();
            JsonNode rootNode = mapper.readTree(jsonResponse);
            String textResult = rootNode.path("candidates").get(0)
                                        .path("content").path("parts").get(0)
                                        .path("text").asText().trim();

            // 💡 여기에 로그를 추가해서 Gemini가 대체 뭐라고 대답했는지 콘솔창에서 확인합니다!
            System.out.println("=== Gemini 브리핑 원본 응답 ===");
            System.out.println(textResult);
            
            // Gemini가 종종 붙이는 마크다운(```json, ```) 제거 디버깅
            textResult = textResult.replaceAll("(?i)```json", "").replaceAll("```", "").trim();
            
            this.latestBriefing = mapper.readValue(textResult, AiBriefingResponseDto.class);
            System.out.println("=== AI 종합 리포트 생성 완료 ===");
            
        } catch (Exception e) {
            System.out.println("AI 종합 리포트 생성 실패 원인: " + e.getMessage());
            this.latestBriefing = null;
        }
    }
}