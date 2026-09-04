package com.example.sentiment.service;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import com.example.sentiment.dto.AiBriefingResponseDto;
import com.example.sentiment.dto.ScrapedNewsItem;
import com.example.sentiment.entity.MarketBriefing;
import com.example.sentiment.repository.MarketBriefingRepository;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
public class GeminiService {

    @Value("${gemini.api.key}")
    private String apiKey;

    private final RestTemplate restTemplate;
    private final MarketBriefingRepository marketBriefingRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiService(RestTemplate restTemplate, MarketBriefingRepository marketBriefingRepository) {
        this.restTemplate = restTemplate;
        this.marketBriefingRepository = marketBriefingRepository;
    }

    @Cacheable(value = "latestBriefing", unless = "#result == null")
    @Transactional(readOnly = true)
    public AiBriefingResponseDto getLatestBriefing() {
        return marketBriefingRepository.findTopByOrderByCreatedAtDesc()
                .map(b -> new AiBriefingResponseDto(b.getSummary(), b.getPros(), b.getCons()))
                .orElse(null);
    }

    /**
     * 여러 기사 제목을 한 번의 프롬프트(Batch)로 Gemini에 전송하여 점수를 일괄 산출합니다.
     * API 왕복 횟수를 N회에서 1회로 줄여 속도와 비용을 획기적으로 절감합니다.
     */
    public Map<Integer, Double> analyzeSentimentScoresBatch(List<ScrapedNewsItem> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyMap();
        }

        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey;

        StringBuilder listBuilder = new StringBuilder();
        for (ScrapedNewsItem item : items) {
            listBuilder.append(item.getId()).append(": ").append(item.getTitle()).append("\n");
        }

        String prompt = "다음 경제 뉴스 제목들이 주식 시장에 미칠 영향을 -1.0부터 1.0 사이의 실수 점수로 평가해줘.\n"
                + "반드시 아래와 같은 JSON 배열 형식으로만 응답해. 마크다운 기호(```json)나 다른 부가 설명은 절대 넣지마.\n"
                + "[{\"id\": 1, \"score\": 0.8}, {\"id\": 2, \"score\": -0.4}]\n\n"
                + "뉴스 목록:\n" + listBuilder;

        Map<Integer, Double> resultMap = new HashMap<>();

        try {
            String requestBody = buildGeminiRequestBody(prompt);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            log.info("Gemini 배치 감성 분석 요청 (총 {}건)", items.size());
            String jsonResponse = restTemplate.postForObject(url, request, String.class);

            if (jsonResponse == null) {
                log.warn("Gemini 응답이 null입니다.");
                return resultMap;
            }

            JsonNode rootNode = objectMapper.readTree(jsonResponse);
            JsonNode candidates = rootNode.path("candidates");
            if (candidates.isEmpty()) {
                log.warn("Gemini 응답에 candidates가 없습니다: {}", jsonResponse);
                return resultMap;
            }

            String textResult = candidates.get(0)
                    .path("content").path("parts").get(0)
                    .path("text").asText().trim();

            textResult = cleanMarkdownJson(textResult);

            JsonNode arrayNode = objectMapper.readTree(textResult);
            if (arrayNode.isArray()) {
                for (JsonNode node : arrayNode) {
                    int id = node.path("id").asInt();
                    double score = node.path("score").asDouble();
                    score = Math.max(-1.0, Math.min(1.0, score));
                    resultMap.put(id, score);
                }
            }
            log.info("Gemini 배치 감성 분석 완료: {}건 산출 성공", resultMap.size());
        } catch (Exception e) {
            log.error("Gemini 배치 분석 중 오류 발생: {}", e.getMessage(), e);
        }

        return resultMap;
    }

    /**
     * 단일 기사 감성 분석 (배치 실패 시 fallback 또는 개별 테스트용)
     */
    public Double analyzeSentimentScore(String newsTitle) {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey;
        String prompt = "경제 뉴스 제목이 주식 시장에 미칠 영향을 -1.0부터 1.0 사이의 실수로만 평가해줘. 설명 없이 오직 숫자만 출력할 것. 뉴스: " + newsTitle;

        try {
            String requestBody = buildGeminiRequestBody(prompt);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            String jsonResponse = restTemplate.postForObject(url, request, String.class);
            if (jsonResponse == null) return null;

            JsonNode rootNode = objectMapper.readTree(jsonResponse);
            String textResult = rootNode.path("candidates").get(0)
                    .path("content").path("parts").get(0)
                    .path("text").asText().trim();

            Pattern pattern = Pattern.compile("-?\\d+(\\.\\d+)?");
            Matcher matcher = pattern.matcher(textResult);

            if (matcher.find()) {
                double score = Double.parseDouble(matcher.group());
                return Math.max(-1.0, Math.min(1.0, score));
            }
            return null;
        } catch (Exception e) {
            log.error("단일 감성 분석 실패: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 수집된 기사들을 종합하여 시장 브리핑을 생성하고 DB에 영속화합니다.
     */
    @CacheEvict(value = "latestBriefing", allEntries = true)
    @Transactional
    public void generateMarketBriefing(List<String> titles) {
        if (titles == null || titles.isEmpty()) {
            return;
        }

        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=" + apiKey;
        String titlesString = String.join("\n", titles);

        String prompt = "다음은 오늘 수집된 실시간 경제 기사 제목들이야.\n" + titlesString +
                "\n이 기사들을 바탕으로 현재 시장 심리를 분석해서 반드시 아래 JSON 형식으로만 답변해. 마크다운 기호(```json)나 다른 설명은 절대 넣지마." +
                "{\"summary\": \"시장 상황 3줄 요약 (핵심 키워드는 <strong>태그로 강조)\", \"pros\": [\"호재1\", \"호재2\"], \"cons\": [\"악재1\", \"악재2\"]}";

        try {
            String requestBody = buildGeminiRequestBody(prompt);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            log.info("Gemini 종합 시장 브리핑 생성 요청 시작 (기사 {}건)", titles.size());
            String jsonResponse = restTemplate.postForObject(url, request, String.class);
            if (jsonResponse == null) return;

            JsonNode rootNode = objectMapper.readTree(jsonResponse);
            String textResult = rootNode.path("candidates").get(0)
                    .path("content").path("parts").get(0)
                    .path("text").asText().trim();

            textResult = cleanMarkdownJson(textResult);

            AiBriefingResponseDto briefingDto = objectMapper.readValue(textResult, AiBriefingResponseDto.class);

            // DB에 브리핑 영속화
            MarketBriefing briefing = new MarketBriefing(
                    briefingDto.getSummary(),
                    briefingDto.getPros(),
                    briefingDto.getCons()
            );
            marketBriefingRepository.save(briefing);

            log.info("AI 종합 시장 브리핑 DB 저장 완료: ID={}", briefing.getId());
        } catch (Exception e) {
            log.error("AI 종합 리포트 생성 및 저장 실패: {}", e.getMessage(), e);
        }
    }

    private String buildGeminiRequestBody(String prompt) throws Exception {
        Map<String, Object> part = Map.of("text", prompt);
        Map<String, Object> content = Map.of("parts", List.of(part));
        Map<String, Object> root = Map.of("contents", List.of(content));
        return objectMapper.writeValueAsString(root);
    }

    private String cleanMarkdownJson(String text) {
        return text.replaceAll("(?i)```json", "")
                .replaceAll("```", "")
                .trim();
    }
}