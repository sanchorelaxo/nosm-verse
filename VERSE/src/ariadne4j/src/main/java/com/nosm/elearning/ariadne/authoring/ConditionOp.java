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
    GTE
}
