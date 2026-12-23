package com.spring.app.service.webhook;

import com.spring.app.config.WebhookProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Which webhook URLs We-Invoice will call. A company can set its own URL, so without these checks it
 * could make the server call internal services (localhost, the private network, cloud metadata).
 */
@Component
@RequiredArgsConstructor
public class WebhookUrlPolicy {

    private final WebhookProperties properties;

    /** "erp.example.com/hook" -> "https://erp.example.com/hook"; null when blank. */
    public static String normalize(String url) {
        if (!StringUtils.hasText(url)) return null;
        String u = url.trim();
        // Only a URL without any scheme gets https:// (ftp://... stays as it is and is refused later)
        return u.contains("://") ? u : "https://" + u;
    }

    /** Checks the form of the URL (when it is saved). Returns the reason it is refused, or null. */
    public String checkSyntax(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return "Webhook URL is invalid";
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) return "Webhook URL must start with https://";
        if (properties.requireHttps() && !scheme.equals("https")) return "Webhook URL must use https://";
        if (!StringUtils.hasText(uri.getHost())) return "Webhook URL is invalid";
        if (uri.getUserInfo() != null) return "Webhook URL must not contain a user name or password";
        return null;
    }

    /** Checks the URL and where its host points to (just before each call). Returns the reason, or null. */
    public String checkTarget(String url) {
        String syntax = checkSyntax(url);
        if (syntax != null || properties.allowPrivateNetworks()) return syntax;
        String host = URI.create(url).getHost();
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (isInternal(address)) {
                    return "Webhook URL points to a private or local network address";
                }
            }
        } catch (UnknownHostException e) {
            return "Webhook host " + host + " was not found";
        }
        return null;
    }

    static boolean isInternal(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
                || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) == 0xfc; // fc00::/7 unique local
        }
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        return first == 0                                   // 0.0.0.0/8
                || (first == 100 && second >= 64 && second <= 127) // 100.64.0.0/10 carrier-grade NAT
                || (first == 198 && (second == 18 || second == 19)); // 198.18.0.0/15 benchmarking
    }
}
