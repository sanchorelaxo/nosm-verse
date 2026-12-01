package com.nosm.elearning.ariadne.authoring;

/**
 * The comparison a link condition applies to a counter's current value before
 * the option is offered. The authoring side spells the operators in lower case
 * ({@code eq, ne, lt, lte, gt, gte}); task 7 parses them case-insensitively.
 */
public enum ConditionOp {
    EQ,
    NE,
    LT,
    LTE,
    GT,
    GTE;

    /** The authoring spellings, in the order the error message lists them. */
    public static final String SUPPORTED = "eq, ne, lt, lte, gt, gte";

    /**
     * Parses an authoring operator case-insensitively: {@code "eq"} and
     * {@code "EQ"} both give {@link #EQ}. Anything outside the six names is
     * refused with the 422 that names the supported set.
     */
    public static ConditionOp parse(String name) {
        if (name != null) {
            String key = name.trim().toUpperCase();
            for (ConditionOp op : values()) {
                if (op.name().equals(key)) {
                    return op;
                }
            }
        }
        throw AuthoringException.unprocessable("unsupported operator " + name
                + "; supported operators are " + SUPPORTED);
    }
}
