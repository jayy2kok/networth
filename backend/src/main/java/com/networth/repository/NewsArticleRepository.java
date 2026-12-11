package com.networth.repository;

import com.networth.model.document.NewsArticleDocument;
import java.time.Instant;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for analyzed news articles. */
public interface NewsArticleRepository extends MongoRepository<NewsArticleDocument, String> {

  /** Lists all news articles for a user. */
  List<NewsArticleDocument> findByUserId(String userId);

  /** Lists a user's pinned articles newest first. */
  List<NewsArticleDocument> findByUserIdAndPinnedTrueOrderByPublishedAtDesc(String userId);

  /** Lists a user's unexpired, unpinned articles newest first. */
  List<NewsArticleDocument> findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
      String userId, Instant now);

  /** Deletes expired, unpinned articles and returns the count. */
  long deleteByPinnedFalseAndExpiresAtBefore(Instant cutoff);

  /** Deletes all news articles for a user. */
  void deleteByUserId(String userId);
}
