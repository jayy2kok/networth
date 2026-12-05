package com.networth.model.document;

import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A liability such as a loan or overdraft. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LiabilityEntry {
  private String id;
  private String name;

  /** HOME_LOAN | PERSONAL_LOAN | CAR_LOAN | EDUCATION_LOAN | OTHER. */
  private String type;

  private Double outstandingAmount;
  private Double emi;
  private Double roi;

  /** REGULAR | OD. */
  private String loanType;

  private String currency;
  private LocalDate firstEmiDate;
  private Integer tenureYears;
  private Integer remainingEmis;
  private Instant createdAt;
  private Instant updatedAt;
}
