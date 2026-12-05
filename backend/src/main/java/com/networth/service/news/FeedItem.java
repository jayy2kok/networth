package com.networth.service.news;

import java.time.Instant;

/** A single item parsed from a news feed. */
public record FeedItem(
    String source, String title, String link, String summary, Instant publishedAt) {}
