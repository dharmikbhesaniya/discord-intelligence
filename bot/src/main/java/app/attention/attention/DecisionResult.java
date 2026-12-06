package app.attention.attention;

import java.math.BigDecimal;
import java.util.List;

/** @param score null when the decision ended before scoring (not eligible) */
public record DecisionResult(Outcome outcome, BigDecimal score, List<String> reasons) {
}
