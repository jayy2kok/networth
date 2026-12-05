package com.networth.model.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A manually tracked or externally valued asset. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("AbbreviationAsWordInName")
public class AssetEntry {
  private String id;
  private String name;

  /** REAL_ESTATE | VEHICLE | JEWELRY | GOLD | OTHER. */
  private String type;

  private Double acquisitionCost;
  private Double currentValue;

  /** Server-computed via FX API. */
  private Double currentValueINR;

  private String currency;

  /** Server-computed: ((currentValue - acquisitionCost) / acquisitionCost) * 100. */
  private Double percentChange;

  private Instant createdAt;
  private Instant updatedAt;
}
