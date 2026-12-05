package com.networth.model.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** An income source in the financial profile. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncomeEntry {
  private String id;

  /** SALARY | RENTAL | FREELANCE | BUSINESS | OTHER. */
  private String source;

  private Double amount;
  private String currency;

  /** Server-computed via FX API. */
  private Double amountInr;

  /** MONTHLY | YEARLY | QUARTERLY. */
  private String frequency;

  private Instant createdAt;
  private Instant updatedAt;
}
