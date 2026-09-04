package com.example.sentiment.entity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
    name = "market_briefing",
    indexes = {
        @Index(name = "idx_market_briefing_created_at", columnList = "createdAt DESC")
    }
)
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor
public class MarketBriefing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String summary;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "market_briefing_pros", joinColumns = @JoinColumn(name = "briefing_id"))
    @Column(name = "pro_item", length = 1000)
    private List<String> pros = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "market_briefing_cons", joinColumns = @JoinColumn(name = "briefing_id"))
    @Column(name = "con_item", length = 1000)
    private List<String> cons = new ArrayList<>();

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public MarketBriefing(String summary, List<String> pros, List<String> cons) {
        this.summary = summary;
        this.pros = pros != null ? pros : new ArrayList<>();
        this.cons = cons != null ? cons : new ArrayList<>();
        this.createdAt = LocalDateTime.now();
    }
}

