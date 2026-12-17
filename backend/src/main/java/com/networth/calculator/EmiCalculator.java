package com.networth.calculator;

import static com.networth.calculator.CalculatorInputs.number;

import com.networth.math.FinancialMath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Seed calculator {@code emi} (PUB-2): standard amortized monthly EMI for a fixed-rate loan. The
 * EMI formula lives in {@link FinancialMath} only, so the loans surface and the public calculator
 * never drift apart.
 */
@Configuration
public class EmiCalculator {

  /** Registers the {@code emi} calculator definition. */
  @Bean
  public CalculatorDefinition emiCalculatorDefinition() {
    return new CalculatorDefinition(
        "emi",
        "Loan EMI",
        CalculatorCategory.LOANS_EMI,
        "Work out the monthly EMI, total interest and total payment for a fixed-rate loan over a "
            + "given tenure.",
        List.of(
            new InputField(
                "principal",
                "Loan amount",
                InputType.CURRENCY,
                true,
                1.0,
                null,
                null,
                List.of(),
                null),
            new InputField(
                "annualRate",
                "Annual interest rate",
                InputType.PERCENT,
                true,
                0.0,
                100.0,
                null,
                List.of(),
                null),
            new InputField(
                "tenureYears",
                "Tenure",
                InputType.NUMBER,
                true,
                1.0,
                50.0,
                null,
                List.of(),
                "years")),
        List.of(
            "EMI = P × r × (1+r)ⁿ ÷ ((1+r)ⁿ − 1), where r = annual rate ÷ 12 and n = tenure in "
                + "months.",
            "The quoted annual rate is charged monthly (÷12) and instalments stay equal for the "
                + "whole tenure.",
            "Money results are rounded to two decimal places."),
        this::compute);
  }

  private Map<String, Object> compute(Map<String, Object> inputs) {
    double principal = number(inputs, "principal");
    double annualRate = number(inputs, "annualRate");
    int months = (int) Math.round(number(inputs, "tenureYears") * 12.0);

    double rawEmi = FinancialMath.emi(principal, annualRate, months);
    double monthlyEmi = FinancialMath.money(rawEmi);
    double totalPayment = FinancialMath.money(rawEmi * months);
    double totalInterest = FinancialMath.money(rawEmi * months - principal);

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("monthlyEmi", monthlyEmi);
    result.put("totalPayment", totalPayment);
    result.put("totalInterest", totalInterest);
    result.put("tenureMonths", months);
    return result;
  }
}