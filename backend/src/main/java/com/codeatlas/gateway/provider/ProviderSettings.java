package com.codeatlas.gateway.provider;

/** Resolved, decrypted settings for one provider. Never serialised to clients. */
public record ProviderSettings(String provider, String apiKey, String baseUrl, String chatModel, String embeddingModel,
                               String region, String secretKey) {

    @Override
    public String toString() {
        return "ProviderSettings[" + provider + ", model=" + chatModel + "]"; // never print keys
    }
}
