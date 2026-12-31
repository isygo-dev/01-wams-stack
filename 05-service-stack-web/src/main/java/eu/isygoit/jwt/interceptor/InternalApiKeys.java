package eu.isygoit.jwt.interceptor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;

/**
 * The APIs a service may call without a user token. Each API has its own static key, independent of KMS:
 * a key opens its API and nothing else. An API whose key is empty stays closed.
 */
@Component
public class InternalApiKeys {

    public static final String HEADER = "X-INTERNAL-API-KEY";

    private final Map<String, String> keysByPath;

    public InternalApiKeys(
            @Value("${app.security.internal.next-code-key:}") String nextCodeKey,
            @Value("${app.security.internal.account-claims-key:}") String accountClaimsKey,
            @Value("${app.security.internal.storage-key:}") String storageKey) {
        this.keysByPath = Map.of(
                "/api/v1/private/key/incremental/", nextCodeKey.trim(),
                "/api/v1/private/account/claims", accountClaimsKey.trim(),
                "/api/v1/private/storage/", storageKey.trim());
    }

    /**
     * @param url the url or request uri of a call
     * @return the key of the API the url belongs to, empty when it is not such an API or its key is not configured
     */
    public Optional<String> keyFor(String url) {
        if (url == null) {
            return Optional.empty();
        }
        return keysByPath.entrySet().stream()
                .filter(entry -> url.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .filter(StringUtils::hasText)
                .findFirst();
    }

    /**
     * @return true when the presented value is the key of the API the request uri belongs to
     */
    public boolean accepts(String requestUri, String presented) {
        return presented != null && keyFor(requestUri)
                .map(key -> MessageDigest.isEqual(
                        presented.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8)))
                .orElse(false);
    }
}
