package com.networth.service;

import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalAllocation;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.ZerodhaCredentialDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.ZerodhaCredentialRepository;
import com.zerodhatech.kiteconnect.KiteConnect;
import com.zerodhatech.kiteconnect.kitehttp.exceptions.KiteException;
import com.zerodhatech.models.Holding;
import com.zerodhatech.models.MFHolding;
import com.zerodhatech.models.Margin;
import com.zerodhatech.models.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/** Integrates with Zerodha Kite Connect using per-user credentials stored in MongoDB. */
@Service
@RequiredArgsConstructor
public class ZerodhaService {
  private final FinancialProfileRepository repository;
  private final MongoTemplate mongoTemplate;
  private final ZerodhaCredentialRepository credentialRepository;
  private final CredentialCryptoService credentialCryptoService;
  private final AnalyticsEventService analyticsEventService;

  /** Masked-credential summary exposed by the credentials endpoints. */
  public record CredentialStatus(boolean configured, String apiKeyMasked, Instant updatedAt) {}

  /** Returns whether the user has stored Zerodha credentials, without exposing secrets. */
  public CredentialStatus getCredentialStatus(String userId) {
    return credentialRepository
        .findByUserId(userId)
        .map(doc -> new CredentialStatus(true, doc.getApiKeyMasked(), doc.getUpdatedAt()))
        .orElseGet(() -> new CredentialStatus(false, null, null));
  }

  /** Validates, encrypts, and upserts the user's Zerodha credentials. */
  public CredentialStatus saveCredentials(String userId, String apiKey, String apiSecret) {
    String trimmedKey = apiKey == null ? null : apiKey.trim();
    String trimmedSecret = apiSecret == null ? null : apiSecret.trim();
    if (trimmedKey == null
        || trimmedKey.isEmpty()
        || trimmedSecret == null
        || trimmedSecret.isEmpty()
        || containsWhitespace(trimmedKey)
        || containsWhitespace(trimmedSecret)) {
      throw new ZerodhaException("API Key and API Secret cannot be blank or contain spaces", 400);
    }
    ZerodhaCredentialDocument doc =
        credentialRepository.findByUserId(userId).orElseGet(ZerodhaCredentialDocument::new);
    doc.setUserId(userId);
    doc.setEncryptedApiKey(credentialCryptoService.encrypt(trimmedKey));
    doc.setEncryptedApiSecret(credentialCryptoService.encrypt(trimmedSecret));
    doc.setApiKeyMasked(maskApiKey(trimmedKey));
    ZerodhaCredentialDocument saved = credentialRepository.save(doc);
    return new CredentialStatus(true, saved.getApiKeyMasked(), saved.getUpdatedAt());
  }

  /** Deletes the user's stored Zerodha credentials. */
  public void deleteCredentials(String userId) {
    credentialRepository.deleteByUserId(userId);
  }

  /** Returns the Zerodha login URL for the user's stored API key. */
  public String getLoginUrl(String userId) {
    ZerodhaCredentials credentials = requireCredentials(userId);
    try (KiteConnect kite = createClient(credentials.apiKey())) {
      return kite.getLoginURL();
    }
  }

  KiteConnect createClient(String key) {
    return new KiteConnect(key);
  }

  /** Summary of a completed Zerodha portfolio sync. */
  public record SyncResult(
      int equitiesCount,
      int mutualFundsCount,
      double cashBalance,
      double totalInvestedValue,
      double totalCurrentValue,
      Instant syncedAt) {}

  /**
   * Synchronizes equities, mutual funds, and cash from Zerodha, recording a completed/failed
   * analytics event. Unconfigured credentials (503 before any attempt) fire no event.
   */
  public SyncResult syncPortfolio(String userId, String requestToken) {
    ZerodhaCredentials credentials = requireCredentials(userId);
    try {
      SyncResult result = doSync(userId, credentials, requestToken);
      analyticsEventService.trackZerodhaSync(userId, true);
      return result;
    } catch (ZerodhaException e) {
      analyticsEventService.trackZerodhaSync(userId, false);
      throw e;
    }
  }

  private SyncResult doSync(String userId, ZerodhaCredentials credentials, String requestToken) {
    List<InvestmentEntry> imported = new ArrayList<>();
    Instant now = Instant.now();
    try (KiteConnect kite = createClient(credentials.apiKey())) {
      User session = kite.generateSession(requestToken, credentials.apiSecret());
      if (session == null || session.accessToken == null || session.accessToken.isBlank()) {
        throw new ZerodhaException("Zerodha authentication failed", 502);
      }
      kite.setAccessToken(session.accessToken);
      List<Holding> holdings = kite.getHoldings();
      List<MFHolding> funds = kite.getMFHoldings();
      Margin margin = kite.getMargins("equity");
      if (holdings == null || funds == null || margin == null) {
        throw new ZerodhaException("Incomplete response from Zerodha", 502);
      }
      String cashText =
          margin.available != null && margin.available.cash != null
              ? margin.available.cash
              : margin.net;
      double cash = Double.parseDouble(cashText);
      if (!Double.isFinite(cash)) {
        throw new IllegalArgumentException();
      }
      // Kite calls have succeeded; read the profile now so previously synced ZERODHA entries can
      // be matched by stable natural key and keep their id/createdAt across re-syncs.
      FinancialProfileDocument profile =
          repository
              .findByUserId(userId)
              .orElseGet(() -> FinancialProfileDocument.builder().userId(userId).build());
      Map<String, InvestmentEntry> existingByKey = indexExistingZerodha(profile);
      for (Holding h : holdings) {
        String symbol = h.tradingSymbol.toUpperCase(Locale.ROOT);
        boolean gold =
            symbol.startsWith("SGB") || symbol.contains("GOLD") || symbol.contains("SILVER");
        boolean international =
            symbol.contains("MON100") || symbol.contains("NASDAQ") || symbol.contains("S&P500");
        boolean etf = symbol.contains("BEES") || symbol.contains("ETF") || gold || international;
        String type = symbol.startsWith("SGB") ? "BONDS" : etf ? "ETF" : "EQUITY";
        InvestmentEntry entry =
            investment(
                h.tradingSymbol, type, h.quantity * h.averagePrice, h.quantity * h.lastPrice, now);
        entry.setUnits((double) h.quantity);
        if (gold) {
          entry.getCategories().add("METALS");
        }
        entry.setIsin(h.isin);
        reuseIdentity(entry, existingByKey);
        imported.add(entry);
      }
      for (MFHolding f : funds) {
        InvestmentEntry entry =
            investment(
                f.fund, "EQUITY", f.quantity * f.averagePrice, f.quantity * f.lastPrice, now);
        entry.setUnits(f.quantity);
        entry.setLatestNav(f.lastPrice);
        entry.setFolio(f.folio);
        reuseIdentity(entry, existingByKey);
        imported.add(entry);
      }
      InvestmentEntry cashEntry =
          investment("Zerodha Trading Balance", "CASH_EQUIVALENT", cash, cash, now);
      reuseIdentity(cashEntry, existingByKey);
      imported.add(cashEntry);
      final double invested =
          imported.stream().mapToDouble(InvestmentEntry::getInvestedValue).sum();
      final double current = imported.stream().mapToDouble(InvestmentEntry::getCurrentValue).sum();

      List<InvestmentEntry> merged = new ArrayList<>();
      if (profile.getInvestments() != null) {
        profile.getInvestments().stream()
            .filter(i -> !"ZERODHA".equals(i.getSource()))
            .forEach(merged::add);
      }
      merged.addAll(imported);
      // A previously synced ZERODHA holding that did not come back this time was sold: prune any
      // goal allocation linking to it from the same Update so a re-sync never leaves dangling
      // (INVESTMENT, removedId) links behind (Issue #37).
      List<String> removedZerodhaIds = removedZerodhaIds(profile, imported);
      List<GoalEntry> goals = pruneGoals(profile, removedZerodhaIds);
      Update update =
          new Update().set("investments", merged).set("updatedAt", now);
      if (goals != null) {
        update.set("goals", goals);
      }
      mongoTemplate.upsert(
          Query.query(Criteria.where("userId").is(userId)), update, FinancialProfileDocument.class);
      return new SyncResult(holdings.size(), funds.size(), cash, invested, current, now);
    } catch (KiteException e) {
      throw new ZerodhaException(
          e.code == 403 || e.code == 401
              ? "Zerodha authentication failed. Check your API Key and API Secret in Settings, "
                  + "then try again."
              : "Zerodha service request failed",
          e.code == 403 || e.code == 401 ? 401 : 502);
    } catch (java.io.IOException | org.json.JSONException e) {
      throw new ZerodhaException("Zerodha service request failed", 502);
    } catch (IllegalArgumentException | NullPointerException e) {
      throw new ZerodhaException("Invalid response from Zerodha", 502);
    }
  }

  private InvestmentEntry investment(
      String name, String type, double invested, double current, Instant now) {
    if (name == null || name.isBlank() || !Double.isFinite(invested) || !Double.isFinite(current)) {
      throw new IllegalArgumentException();
    }
    return InvestmentEntry.builder()
        .id(UUID.randomUUID().toString())
        .name(name)
        .investmentType(type)
        .categories(new ArrayList<>(List.of("LIQUID", "DOMESTIC")))
        .investedValue(invested)
        .investedValueINR(invested)
        .currentValue(current)
        .currentValueINR(current)
        .currency("INR")
        .source("ZERODHA")
        .createdAt(now)
        .updatedAt(now)
        .build();
  }

  /**
   * Indexes the profile's existing {@code source=ZERODHA} entries by their stable natural key so
   * re-syncs can keep each holding's id/createdAt instead of generating fresh ones (Issue #36).
   * Duplicates sharing a key keep only the first entry.
   */
  private static Map<String, InvestmentEntry> indexExistingZerodha(
      FinancialProfileDocument profile) {
    Map<String, InvestmentEntry> index = new HashMap<>();
    if (profile.getInvestments() == null) {
      return index;
    }
    for (InvestmentEntry entry : profile.getInvestments()) {
      if (!"ZERODHA".equals(entry.getSource())) {
        continue;
      }
      String key = naturalKey(entry);
      if (key != null) {
        index.putIfAbsent(key, entry);
      }
    }
    return index;
  }

  /**
   * Stable natural key for a ZERODHA entry: {@code type:isin:<isin>} when an ISIN is present,
   * {@code type:folio:<folio>:<name>} for mutual funds with a folio, otherwise
   * {@code type:<name>}. Returns {@code null} for entries that cannot be matched.
   */
  private static String naturalKey(InvestmentEntry entry) {
    String type = entry.getInvestmentType();
    if (type == null || type.isBlank()) {
      return null;
    }
    String isin = entry.getIsin();
    if (isin != null && !isin.isBlank()) {
      return type + ":isin:" + isin;
    }
    String folio = entry.getFolio();
    String name = entry.getName();
    if (folio != null && !folio.isBlank() && name != null && !name.isBlank()) {
      return type + ":folio:" + folio + ":" + name;
    }
    if (name != null && !name.isBlank()) {
      return type + ":" + name;
    }
    return null;
  }

  /**
   * Reuses the matched old entry's {@code id} and {@code createdAt}, claiming the key so two new
   * entries never claim the same old identity. Unmatched entries keep their fresh UUID.
   */
  private static void reuseIdentity(
      InvestmentEntry entry, Map<String, InvestmentEntry> existingByKey) {
    String key = naturalKey(entry);
    if (key == null) {
      return;
    }
    InvestmentEntry prior = existingByKey.remove(key);
    if (prior != null) {
      entry.setId(prior.getId());
      entry.setCreatedAt(prior.getCreatedAt());
    }
  }

  /**
   * Ids of previously synced {@code source=ZERODHA} entries that did not survive this re-sync —
   * sold/removed holdings. Stable identities mean a still-held entry keeps its old id via
   * {@link #reuseIdentity}, so everything else indexed from the last sync is exactly the removed
   * set (Issue #37).
   */
  private static List<String> removedZerodhaIds(
      FinancialProfileDocument profile, List<InvestmentEntry> imported) {
    Set<String> importedIds = new HashSet<>();
    for (InvestmentEntry entry : imported) {
      importedIds.add(entry.getId());
    }
    List<String> removed = new ArrayList<>();
    if (profile.getInvestments() != null) {
      for (InvestmentEntry entry : profile.getInvestments()) {
        if ("ZERODHA".equals(entry.getSource()) && !importedIds.contains(entry.getId())) {
          removed.add(entry.getId());
        }
      }
    }
    return removed;
  }

  /**
   * Removes {@code (INVESTMENT, removedId)} allocations from every goal linked to a sold Zerodha
   * holding, so the goal falls back to {@code GoalEntry.currentValue} instead of rendering a
   * dangling slice. Returns the pruned goals list, or {@code null} when nothing changed (so the
   * caller skips the Mongo {@code goals} write).
   */
  private static List<GoalEntry> pruneGoals(
      FinancialProfileDocument profile, List<String> removedZerodhaIds) {
    if (removedZerodhaIds.isEmpty()
        || profile.getGoals() == null
        || profile.getGoals().isEmpty()) {
      return null;
    }
    Set<String> sold = new HashSet<>(removedZerodhaIds);
    boolean changed = false;
    for (GoalEntry goal : profile.getGoals()) {
      if (goal.getAllocations() == null) {
        continue;
      }
      List<GoalAllocation> kept = new ArrayList<>();
      for (GoalAllocation allocation : goal.getAllocations()) {
        if (allocation != null
            && "INVESTMENT".equals(allocation.getAssetType())
            && sold.contains(allocation.getAssetId())) {
          changed = true;
        } else {
          kept.add(allocation);
        }
      }
      goal.setAllocations(kept);
    }
    return changed ? profile.getGoals() : null;
  }

  private ZerodhaCredentials requireCredentials(String userId) {
    ZerodhaCredentialDocument doc = credentialRepository.findByUserId(userId).orElse(null);
    if (doc == null) {
      throw new ZerodhaException(
          "Zerodha API Key and Secret are not configured. Please add them in Settings first.",
          503);
    }
    String apiKey;
    String apiSecret;
    try {
      apiKey = credentialCryptoService.decrypt(doc.getEncryptedApiKey());
      apiSecret = credentialCryptoService.decrypt(doc.getEncryptedApiSecret());
    } catch (CredentialCryptoService.CredentialCryptoException e) {
      throw new ZerodhaException(
          "Stored Zerodha credentials could not be decrypted. Please re-save them in Settings.",
          422);
    }
    return new ZerodhaCredentials(apiKey, apiSecret);
  }

  private static boolean containsWhitespace(String value) {
    return value.chars().anyMatch(Character::isWhitespace);
  }

  private static String maskApiKey(String apiKey) {
    int length = apiKey.length();
    if (length >= 8) {
      return apiKey.substring(0, 4) + "••••" + apiKey.substring(length - 4);
    }
    if (length >= 4) {
      return "••••" + apiKey.substring(length - 2);
    }
    return "••••";
  }

  /** Decrypted credential pair resolved for a single user. */
  private record ZerodhaCredentials(String apiKey, String apiSecret) {}

  /** Signals a Zerodha integration failure with an HTTP status code. */
  public static class ZerodhaException extends RuntimeException {
    private final int status;

    /** Creates the exception with a message and HTTP status code. */
    public ZerodhaException(String message, int status) {
      super(message);
      this.status = status;
    }

    public int getStatus() {
      return status;
    }
  }
}
