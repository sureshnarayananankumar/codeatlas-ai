package com.codeatlas.engine.agent;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Hard limits for one workflow run: steps, tool calls, delegation depth, tokens and wall-clock time. */
public final class ExecutionBudget {

    public static final class BudgetExceededException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public BudgetExceededException(String msg) {
            super(msg);
        }
    }

    private final int maxSteps;
    private final int maxToolCalls;
    private final int maxDepth;
    private final long maxTokens;
    private final long deadlineNanos;
    private final AtomicInteger steps = new AtomicInteger();
    private final AtomicInteger toolCalls = new AtomicInteger();
    private final AtomicLong tokens = new AtomicLong();

    public ExecutionBudget(int maxSteps, int maxToolCalls, int maxDepth, long maxTokens, Duration timeout) {
        this.maxSteps = maxSteps;
        this.maxToolCalls = maxToolCalls;
        this.maxDepth = maxDepth;
        this.maxTokens = maxTokens;
        this.deadlineNanos = System.nanoTime() + timeout.toNanos();
    }

    public static ExecutionBudget defaults() {
        return new ExecutionBudget(12, 30, 2, 60_000, Duration.ofMinutes(5));
    }

    public void step() {
        checkTime();
        if (steps.incrementAndGet() > maxSteps) throw new BudgetExceededException("Step budget exhausted (" + maxSteps + ")");
    }

    public void toolCall() {
        checkTime();
        if (toolCalls.incrementAndGet() > maxToolCalls) throw new BudgetExceededException("Tool-call budget exhausted (" + maxToolCalls + ")");
    }

    public void tokens(long n) {
        if (tokens.addAndGet(n) > maxTokens) throw new BudgetExceededException("Token budget exhausted (" + maxTokens + ")");
    }

    public void depth(int depth) {
        if (depth > maxDepth) throw new BudgetExceededException("Delegation depth " + depth + " exceeds limit " + maxDepth);
    }

    public void checkTime() {
        if (System.nanoTime() > deadlineNanos) throw new BudgetExceededException("Run timed out");
    }

    public int stepsUsed() {
        return steps.get();
    }

    public int toolCallsUsed() {
        return toolCalls.get();
    }

    public long tokensUsed() {
        return tokens.get();
    }

    public int maxSteps() {
        return maxSteps;
    }

    public long maxTokens() {
        return maxTokens;
    }
}
