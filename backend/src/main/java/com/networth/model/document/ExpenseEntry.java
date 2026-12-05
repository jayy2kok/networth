package com.networth.model.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A recurring or one-off expense in the financial profile. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("AbbreviationAsWordInName")
public class ExpenseEntry {
  private String id;
  private String name;

  /** NEED | WANT | SAVINGS. */
  private String category;

  private Double amount;

  /** MONTHLY | YEARLY | QUARTERLY. */
  private String frequency;

  private String currency;

  /** Server-computed: normalised to monthly INR. */
  private Double monthlyAmountINR;

  /** Server-computed: normalised to annual INR. */
  private Double annualAmountINR;

  private Boolean isProjected;
  private Boolean includeInRunway;
  private Boolean includeInFIRE;
}
