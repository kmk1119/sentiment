package com.example.sentiment.entity; // 본인 패키지명 확인

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Article {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title; // 뉴스 제목
    private String url;   // 뉴스 링크
    
    // 👈 뉴스 기사의 감성 점수를 저장할 컬럼 (-1.0 ~ 1.0)
    private Double sentimentScore;

    // 뉴스 기사 수집 시점의 타임스탬프를 저장할 컬럼
    private LocalDateTime createdAt = LocalDateTime.now();

    // Getter & Setter
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String setTitle(String title) { this.title = title; return title; }
    public String getTitle() { return title; }

    public String setUrl(String url) { this.url = url; return url; }
    public String getUrl() { return url; }

    public Double getSentimentScore() { return sentimentScore; }
    public void setSentimentScore(Double sentimentScore) { this.sentimentScore = sentimentScore; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}