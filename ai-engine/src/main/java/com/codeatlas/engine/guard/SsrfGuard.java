package com.codeatlas.engine.guard;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;

/**
 * Validates outbound URLs (MCP endpoints, provider base URLs, webhook targets) against SSRF.
 * Only http(s); rejects credentials in URLs, non-standard ports unless allowed, and any host that resolves
 * to loopback, private, link-local (incl. cloud metadata 169.254.169.254), CGNAT, multicast or unspecified ranges.
 */
public final class SsrfGuard {

    public static final class BlockedUrlException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public BlockedUrlException(String msg) {
            super(msg);
        }
    }

    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final Set<String> allowedPrivateHosts;
    private final Resolver resolver;
    private final boolean requireHttps;

    public SsrfGuard(Set<String> allowedPrivateHosts, boolean requireHttps) {
        this(allowedPrivateHosts, requireHttps, InetAddress::getAllByName);
    }

    public SsrfGuard(Set<String> allowedPrivateHosts, boolean requireHttps, Resolver resolver) {
        this.allowedPrivateHosts = allowedPrivateHosts;
        this.requireHttps = requireHttps;
        this.resolver = resolver;
    }

    public URI validate(String url) {
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new BlockedUrlException("Malformed URL");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) throw new BlockedUrlException("Scheme not allowed: " + scheme);
        if (uri.getRawUserInfo() != null) throw new BlockedUrlException("Credentials in URL are not allowed");
        String host = uri.getHost();
        if (host == null || host.isBlank()) throw new BlockedUrlException("Missing host");
        host = host.toLowerCase(Locale.ROOT);
        // Operator-approved hosts (e.g. a self-hosted Ollama on a private network) bypass the internal-address checks.
        if (allowedPrivateHosts.contains(host)) return uri;
        if (scheme.equals("http") && requireHttps) throw new BlockedUrlException("Scheme not allowed: http (https required)");
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".internal") || host.endsWith(".local")) {
            throw new BlockedUrlException("Internal host not allowed: " + host);
        }
        int port = uri.getPort();
        if (port != -1 && port != 80 && port != 443 && port != 8080 && port != 8443) {
            throw new BlockedUrlException("Port not allowed: " + port);
        }
        InetAddress[] addrs;
        try {
            addrs = resolver.resolve(host);
        } catch (UnknownHostException e) {
            throw new BlockedUrlException("Host does not resolve: " + host);
        }
        for (InetAddress a : addrs) {
            if (isInternal(a)) throw new BlockedUrlException("Host resolves to an internal address: " + host);
        }
        return uri;
    }

    public static boolean isInternal(InetAddress a) {
        if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int b0 = b[0] & 0xff, b1 = b[1] & 0xff;
            if (b0 == 100 && b1 >= 64 && b1 <= 127) return true;   // CGNAT 100.64/10
            if (b0 == 0) return true;                              // 0.0.0.0/8
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return true;  // benchmarking 198.18/15
            if (b0 >= 224) return true;                            // multicast/reserved
        }
        if (a instanceof Inet6Address) {
            int b0 = b[0] & 0xff;
            if ((b0 & 0xfe) == 0xfc) return true;                  // fc00::/7 unique local
            // IPv4-mapped ::ffff:a.b.c.d
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapped = false;
            if (mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                try {
                    return isInternal(InetAddress.getByAddress(new byte[]{b[12], b[13], b[14], b[15]}));
                } catch (UnknownHostException e) {
                    return true;
                }
            }
        }
        return false;
    }
}
