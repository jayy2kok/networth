package com.networth.calculator;

import static com.networth.calculator.CalculatorInputs.number;

import com.networth.math.FinancialMath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Seed calculator {@code sip-growth} (PUB-2): future value of a monthly SIP whose contribution
 * steps up by an annual percentage, compounded monthly.
 */
@Configuration
public class SipGrowthCalculator {

  /** Registers the {@code sip-growth} calculator definition. */
  @Bean
  public CalculatorDefinition sipGrowthCalculatorDefinition() {
    return new CalculatorDefinition(
        "sip-growth",
        "SIP Growth",
        CalculatorCategory.INVESTMENTS,
        "Project how a monthly SIP grows with a fixed annual return and an optional annual "
            + "step-up in the amount invested.",
        List.of(
            new InputField(
                "monthlyInvestment",
                "Monthly investment",
                InputType.CURRENCY,
                true,
                1.0,
                null,
                null,
                List.of(),
                null),
            new InputField(
                "annualReturn",
                "Expected annual return",
                InputType.PERCENT,
                false,
                0.0,
                40.0,
                12.0,
                List.of(),
                null),
            new InputField(
                "years",
                "Investment horizon",
                InputType.NUMBER,
                true,
                1.0,
                50.0,
                null,
                List.of(),
                "years"),
            new InputField(
                "annualStepUp",
                "Annual step-up of the SIP amount",
                InputType.PERCENT,
                false,
                0.0,
                50.0,
                0.0,
                List.of(),
                null)),
        List.of(
            "SIP contributions are made at the start of each month and rise by the annual step-up "
                + "percent once per year.",
            "Monthly returns = annual return ÷ 12, compounded monthly across the whole horizon.",
            "Money results are rounded to two decimal places."),
        this::compute);
  }

  private Map<String, Object> compute(Map<String, Object> inputs) {
    double monthlyInvestment = number(inputs, "monthlyInvestment");
    double annualReturn = number(inputs, "annualReturn");
    int years = (int) number(inputs, "years");
    double annualStepUp = number(inputs, "annualStepUp");

    FinancialMath.SipResult sip =
        FinancialMath.sipGrowth(monthlyInvestment, annualReturn, annualStepUp, years);
    double futureValue = FinancialMath.money(sip.futureValue());
    double investedAmount = FinancialMath.money(sip.invested());

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("investedAmount", investedAmount);
    result.put("futureValue", futureValue);
    result.put("wealthGained", FinancialMath.money(futureValue - investedAmount));
    return result;
  }
}