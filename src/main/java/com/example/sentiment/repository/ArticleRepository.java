package com.example.sentiment.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.sentiment.entity.Article;

public interface ArticleRepository extends JpaRepository<Article, Long> {
    List<Article> findTop50ByOrderByCreatedAtDesc();
    boolean existsByUrl(String url);
}