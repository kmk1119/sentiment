package com.example.sentiment.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.sentiment.entity.Article;

public interface ArticleRepository extends JpaRepository<Article, Long> {
}