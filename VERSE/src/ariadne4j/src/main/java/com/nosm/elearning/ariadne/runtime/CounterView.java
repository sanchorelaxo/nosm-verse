package com.nosm.elearning.ariadne.runtime;

/**
 * A visible counter as the runtime shows it: its name, its current value for the
 * session, and the target it counts toward. Only visible counters are ever
 * carried on a {@link NodeView}; a hidden counter is never emitted.
 */
public record CounterView(String name, int value, int outOf) {
}
