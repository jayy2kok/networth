package com.networth.calculator;

import static com.networth.calculator.CalculatorInputs.number;

import com.networth.math.FinancialMath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Seed calculator {@code fire} (PUB-2): the 25× target corpus plus the Coast-aware years to reach
 * it, compounding the current corpus and monthly savings at the real (inflation-adjusted) rate.
 * Reuses the same TVM maths as {@code CalculationService} via {@link FinancialMath} — no duplicated
 * formulas.
 */
@Configuration
public class FireCalculator {

  /** Registers the {@code fire} calculator definition. */
  @Bean
  public CalculatorDefinition fireCalculatorDefinition() {
    return new CalculatorDefinition(
        "fire",
        "FIRE Corpus",
        CalculatorCategory.RETIREMENT_SAVINGS,
        "Estimate your FIRE corpus (25× annual expenses) and the years remaining to reach it, "
            + "compounding your current corpus and monthly savings at a real (inflation-adjusted) "
            + "annual return.",
        List.of(
            new InputField(
                "monthlyExpenses",
                "Monthly expenses",
                InputType.CURRENCY,
                true,
                1.0,
                null,
                null,
                List.of(),
                null),
            new InputField(
                "currentCorpus",
                "Current corpus",
                InputType.CURRENCY,
                false,
                0.0,
                null,
                0.0,
                List.of(),
                null),
            new InputField(
                "monthlySavings",
                "Monthly savings",
                InputType.CURRENCY,
                false,
                0.0,
                null,
                0.0,
                List.of(),
                null),
            new InputField(
                "expectedReturn",
                "Expected annual return",
                InputType.PERCENT,
                false,
                0.0,
                40.0,
                12.0,
                List.of(),
                null),
            new InputField(
                "inflation",
                "Expected annual inflation",
                InputType.PERCENT,
                false,
                0.0,
                20.0,
                6.0,
                List.of(),
                null)),
        List.of(
            "FIRE corpus = 25 × annual expenses (the classic 4% safe-withdrawal rule), where "
                + "annual expenses = monthly expenses × 12.",
            "Your corpus and monthly savings grow at the real monthly rate "
                + "((1 + return)/(1 + inflation))^(1/12) − 1 every month until the target is "
                + "reached.",
            "Expenses, savings and returns are assumed to stay constant through retirement "
                + "planning."),
        this::compute);
  }

  private Map<String, Object> compute(Map<String, Object> inputs) {
    double monthlyExpenses = number(inputs, "monthlyExpenses");
    double currentCorpus = number(inputs, "currentCorpus");
    double monthlySavings = number(inputs, "monthlySavings");
    double expectedReturn = number(inputs, "expectedReturn");
    double inflation = number(inputs, "inflation");

    double fireTarget = FinancialMath.money(monthlyExpenses * 12 * 25);
    Double yearsToFire =
        FinancialMath.yearsToFire(
            fireTarget, currentCorpus, monthlySavings, expectedReturn / 100, inflation / 100);
    double fireProgress =
        fireTarget > 0 ? Math.min(100.0, (currentCorpus / fireTarget) * 100) : 0.0;

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("fireTarget", FinancialMath.money(fireTarget));
    result.put("currentCorpus", FinancialMath.money(currentCorpus));
    result.put("fireGap", FinancialMath.money(Math.max(0.0, fireTarget - currentCorpus)));
    result.put("fireProgressPercent", FinancialMath.money(fireProgress));
    // null when the target is unreachable from the given savings pace.
    result.put("yearsToFire", yearsToFire == null ? null : FinancialMath.money(yearsToFire));
    return result;
  }
}