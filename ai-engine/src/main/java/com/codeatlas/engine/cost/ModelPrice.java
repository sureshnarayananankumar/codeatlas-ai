package com.codeatlas.engine.cost;

/** Price per one million tokens, in USD. Values are configuration, editable by administrators. */
public record ModelPrice(String provider, String model, double inputPerMillion, double outputPerMillion) {

    public double cost(long inputTokens, long outputTokens) {
        return inputTokens / 1_000_000.0 * inputPerMillion + outputTokens / 1_000_000.0 * outputPerMillion;
    }
}
