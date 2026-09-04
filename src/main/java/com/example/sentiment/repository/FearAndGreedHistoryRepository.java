package com.example.sentiment.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.sentiment.entity.FearAndGreedHistory;

public interface FearAndGreedHistoryRepository extends JpaRepository<FearAndGreedHistory, Long> {
    Optional<FearAndGreedHistory> findTopByOrderByCreatedAtDesc();
    List<FearAndGreedHistory> findTop30ByOrderByCreatedAtDesc();
}

