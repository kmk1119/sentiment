package com.example.sentiment.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.sentiment.entity.MarketBriefing;

public interface MarketBriefingRepository extends JpaRepository<MarketBriefing, Long> {
    Optional<MarketBriefing> findTopByOrderByCreatedAtDesc();
}

