package com.example.sentiment.entity; // 본인 패키지명 확인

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
    
    // 나중에 감성 분석 로직이 완성되면 이 필드에 점수를 채워 넣을 예정입니다.
    private Double sentimentScore; 
}