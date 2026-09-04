package com.example.sentiment.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiBriefingResponseDto {
    private String summary;          // 3줄 요약 텍스트
    private List<String> pros;       // 상승 모멘텀 (호재) 리스트
    private List<String> cons;       // 하방 리스크 (악재) 리스트
}