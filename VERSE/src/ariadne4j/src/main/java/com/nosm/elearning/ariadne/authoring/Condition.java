package com.nosm.elearning.ariadne.authoring;

/**
 * A guard on one link: the option is offered only when {@code counter} compares
 * to {@code value} under {@code op}. A link with a null condition is always
 * offered; task 7 sets the condition once counters exist.
 */
public record Condition(String counter, ConditionOp op, int value) {
}
