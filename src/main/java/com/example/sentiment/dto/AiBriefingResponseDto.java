package com.example.sentiment.dto; // 본인의 패키지 경로에 맞게 수정하세요

import java.util.List;

import lombok.Data;

@Data
public class AiBriefingResponseDto {
    private String summary;          // 3줄 요약 텍스트
    private List<String> pros;       // 상승 모멘텀 (호재) 리스트
    private List<String> cons;       // 하방 리스크 (악재) 리스트
}