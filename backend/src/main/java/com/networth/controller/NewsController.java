package com.networth.controller;

import com.networth.model.document.NewsArticleDocument;
import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.NewsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes portfolio news listing, pinning, and refresh endpoints. */
@RestController
@RequestMapping("/api/news")
@RequiredArgsConstructor
@Tag(name = "News Analyzer")
public class NewsController {

  private final NewsService newsService;

  private String uid(HttpServletRequest req) {
    return (String) req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  /** Lists recent and pinned news for the authenticated user. */
  @GetMapping
  @Operation(operationId = "getNews", summary = "List recent and pinned portfolio news")
  public ResponseEntity<List<NewsArticleDocument>> list(HttpServletRequest req) {
    return ResponseEntity.ok(newsService.list(uid(req)));
  }

  /** Pins or unpins a news article. */
  @PatchMapping("/{id}")
  @Operation(operationId = "pinNewsArticle", summary = "Pin or unpin a news article")
  public ResponseEntity<NewsArticleDocument> setPinned(
      HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Boolean> body) {
    boolean pinned = Boolean.TRUE.equals(body.get("pinned"));
    return ResponseEntity.ok(newsService.setPinned(uid(req), id, pinned));
  }

  /** Fetches and analyzes news for the authenticated user on demand. */
  @PostMapping("/refresh")
  @Operation(operationId = "refreshNews", summary = "Fetch and analyze news now")
  public ResponseEntity<Map<String, Object>> refresh(HttpServletRequest req) {
    DemoActionGuard.rejectIfDemo(req, "News refresh is disabled in demo mode");
    String userId = uid(req);
    // Feed + article + AI calls can take minutes; do not hold the request.
    Thread.startVirtualThread(() -> newsService.refresh(userId));
    return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("started", true));
  }
}
