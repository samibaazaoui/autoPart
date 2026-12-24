package org.example.backend.provider;

import lombok.extern.slf4j.Slf4j;
import org.example.backend.dto.TecDocPartDTO;
import org.example.backend.dto.TecDocResultDTO;
import org.example.backend.dto.TecDocSearchRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

import java.net.URI;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

@Slf4j
@Component
public class TecDocAdapter {

    private static final int PER_PAGE = 100;
    /** Page size of the product catalogue endpoint (raise it if the API accepts more than 100). */
    private static final int PRODUCT_PER_PAGE = 100;
    /** Extra equally-good categories kept in reserve, tried only if the first ones return no article. */
    private static final int CATEGORY_FALLBACKS = 2;
    private static final int MODEL_MAX_PAGES = 10;
    private static final int VEHICLE_MAX_PAGES = 5;
    private static final int PRODUCT_MAX_PAGES = 40;
    private static final int ARTICLE_MAX_PAGES = 1;
    private static final int MEDIA_MAX_PAGES = 10;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    /** Delay between two media requests, to stay under the provider rate limit. */
    private static final long IMAGE_DELAY_MS = 300;
    private static final long PRODUCT_PAGE_DELAY_MS = 150;
    private static final long RETRY_DELAY_MS = 1500;

    /** Body variants that are only kept when the request explicitly asks for them. */
    /** Derivative body styles: kept only when the request names one explicitly. */
    private static final Pattern MODEL_DERIVATIVE = Pattern.compile(
            "\\b(van|estate|grandtour|break|combi|variant|sportsvan|alltrack|"
                    + "convertible|cabriolet|cabrio|plus|country|cross|tourer|mpv)\\b");
    private static final List<String> IMAGE_EXTENSIONS =
            List.of(".webp", ".jpg", ".jpeg", ".png", ".gif");

    /** Grammar words, ignored when comparing product names (not a translation table). */
    private static final Set<String> STOP_WORDS = Set.of(
            "de", "du", "des", "la", "le", "les", "l", "d", "a", "au", "aux", "et", "ou", "en",
            "un", "une", "pour", "the", "of", "for", "and", "with", "set", "kit", "jeu");

    /**
     * Left/right words are not part of a product name. Front/rear are kept in the query on purpose:
     * they are part of names such as "Feu arrière" (they are still scored by positionScore).
     */
    private static final Set<String> POSITION_WORDS = Set.of(
            "gauche", "droit", "droite", "left", "right");

    private final WebClient client;
    private final int langId;
    private final int typeId;
    private final int countryFilterId;
    private final int maxVehicles;
    private final int maxCategories;
    private final int maxParts;
    private final boolean fetchAllImages;
    private final int maxImages;

    private final List<String> searchLanguageCodes;
    private final List<String> preferredSuppliers;
    private volatile List<Integer> searchLangIds;
    private final Map<String, Map<Integer, String>> vehicleProductCache = new ConcurrentHashMap<>();
    private final Map<String, Integer> manufacturerIdCache = new ConcurrentHashMap<>();

    // Quota savers: these lookups rarely change, so they are fetched once and reused.
    private final Map<String, List<Integer>> modelIdsCache = new ConcurrentHashMap<>();
    private final Map<String, List<Integer>> vehicleIdsCache = new ConcurrentHashMap<>();
    private final Map<String, CachedResult> resultCache = new ConcurrentHashMap<>();
    private final AtomicLong apiCalls = new AtomicLong();

    private static final long RESULT_CACHE_TTL_MS = Duration.ofHours(24).toMillis();
    private static final int RESULT_CACHE_MAX = 500;

    private record CachedResult(TecDocResultDTO result, long expiresAt) {}

    public TecDocAdapter(
            WebClient.Builder builder,
            @Value("${tecdoc.base-url}") String baseUrl,
            @Value("${tecdoc.lang-id:4}") int langId,
            @Value("${tecdoc.type-id:1}") int typeId,
            @Value("${tecdoc.country-filter-id:63}") int countryFilterId,
            @Value("${tecdoc.api-key:}") String apiKey,
            @Value("${tecdoc.api-key-header:X-Api-Key}") String apiKeyHeader,
            @Value("${tecdoc.max-vehicles:1}") int maxVehicles,
            @Value("${tecdoc.max-categories:1}") int maxCategories,
            @Value("${tecdoc.max-parts:5}") int maxParts,
            @Value("${tecdoc.fetch-all-images:false}") boolean fetchAllImages,
            @Value("${tecdoc.max-images:3}") int maxImages,
            @Value("${tecdoc.search-languages:en,fr}") String searchLanguages,
            @Value("${tecdoc.preferred-suppliers:}") String preferredSuppliers) {

        if (!StringUtils.hasText(baseUrl)) {
            throw new IllegalArgumentException("tecdoc.base-url must not be empty");
        }

        WebClient.Builder webClientBuilder = builder.clone()
                .baseUrl(baseUrl.replaceAll("/+$", ""))
                .codecs(configurer -> configurer.defaultCodecs()
                        .maxInMemorySize(16 * 1024 * 1024));

        if (StringUtils.hasText(apiKey)) {
            webClientBuilder.defaultHeader(apiKeyHeader, apiKey);
        } else {
            log.warn("[TECDOC] API key is empty. TecDoc requests may be rejected.");
        }

        this.client = webClientBuilder.build();
        this.langId = langId;
        this.typeId = typeId;
        this.countryFilterId = countryFilterId;
        this.maxVehicles = Math.max(1, maxVehicles);
        this.maxCategories = Math.max(1, maxCategories); // max productIds kept for a query
        this.maxParts = Math.max(1, maxParts);
        this.fetchAllImages = fetchAllImages;
        this.maxImages = Math.max(1, maxImages);
        this.searchLanguageCodes = Arrays.stream(searchLanguages.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(s -> s.toLowerCase(Locale.ROOT))
                .toList();
        this.preferredSuppliers = Arrays.stream(preferredSuppliers.split(","))
                .map(this::normalize)
                .filter(StringUtils::hasText)
                .toList();
    }

    // ------------------------------------------------------------------ public API

    public TecDocResultDTO search(TecDocSearchRequest req) {
        if (req == null) {
            throw new IllegalArgumentException("TecDoc search request must not be null");
        }

        String cacheKey = cacheKey(req);
        CachedResult hit = resultCache.get(cacheKey);
        if (hit != null && hit.expiresAt() > System.currentTimeMillis()) {
            log.info("[TECDOC] Served from cache (0 API calls): {}", cacheKey);
            return hit.result();
        }

        long callsBefore = apiCalls.get();

        List<TecDocPartDTO> parts = StringUtils.hasText(req.getReference())
                ? searchByReference(req.getReference().trim())
                : searchByVehicle(req);

        // Filters and ranking are already applied at this point: limit last.
        if (parts.size() > maxParts) {
            parts = new ArrayList<>(parts.subList(0, maxParts));
        }

        if (fetchAllImages) {
            for (TecDocPartDTO part : parts) {
                enrichImages(part);
                pause(IMAGE_DELAY_MS);
            }
        }

        TecDocResultDTO result = new TecDocResultDTO(parts.size(), parts);

        if (!parts.isEmpty()) { // never cache an empty (possibly failed) search
            if (resultCache.size() >= RESULT_CACHE_MAX) {
                resultCache.clear();
            }
            resultCache.put(cacheKey,
                    new CachedResult(result, System.currentTimeMillis() + RESULT_CACHE_TTL_MS));
        }

        log.info("[TECDOC] Search used {} API call(s)", apiCalls.get() - callsBefore);
        return result;
    }

    private String cacheKey(TecDocSearchRequest req) {
        if (StringUtils.hasText(req.getReference())) {
            return "ref:" + alphaNum(req.getReference());
        }
        return "veh:" + normalizeBrand(req.getBrand()) + "|" + normalize(req.getModel())
                + "|" + req.getVehicleYear() + "|" + normalize(req.getName());
    }

    // ------------------------------------------------------------------ search by reference

    private List<TecDocPartDTO> searchByReference(String reference) {
        Map<Long, TecDocPartDTO> result = new LinkedHashMap<>();

        // 1) Exact match on article number (V3).
        collect(result, safeGet(uri -> uri
                .path("/v3/part-identifier/exact-search-articles-by-article-no")
                .queryParam("langId", langId)
                .queryParam("articleNo", "{articleNo}")
                .queryParam("withImages", 1)
                .build(reference)));

        // 2) Partial article-number match if the exact search returned nothing.
        if (result.isEmpty()) {
            collect(result, safeGet(uri -> uri
                    .path("/v3/part-identifier/search-articles-by-article-no")
                    .queryParam("langId", langId)
                    .queryParam("articleType", "ArticleNumber")
                    .queryParam("articleNo", "{articleNo}")
                    .build(reference)));
        }

        // 3) The reference may be an OEM, IAM or EAN number.
        for (String articleType : List.of("OENumber", "IAMNumber", "EAN")) {
            if (!result.isEmpty()) {
                break;
            }

            collect(result, safeGet(uri -> uri
                    .path("/artlookup/search-articles-by-article-no")
                    .queryParam("langId", langId)
                    .queryParam("articleType", articleType)
                    .queryParam("articleNo", "{articleNo}")
                    .queryParam("page", 1)
                    .queryParam("perPage", PER_PAGE)
                    .build(reference)));
        }

        return rank(result.values(), List.of(), reference, null);
    }

    // ------------------------------------------------------------------ search by vehicle + product name

    private List<TecDocPartDTO> searchByVehicle(TecDocSearchRequest req) {
        if (!StringUtils.hasText(req.getName())
                || !StringUtils.hasText(req.getBrand())
                || !StringUtils.hasText(req.getModel())) {
            throw new IllegalArgumentException(
                    "name, brand and model are required when reference is empty");
        }

        Integer manufacturerId = findManufacturerId(req.getBrand());
        if (manufacturerId == null) {
            log.warn("[TECDOC] Manufacturer not found: {}", req.getBrand());
            return List.of();
        }

        String lookupKey = manufacturerId + ":" + normalize(req.getModel()) + ":" + req.getVehicleYear();

        List<Integer> modelIds = modelIdsCache.get(lookupKey);
        if (modelIds == null) {
            modelIds = findModelIds(manufacturerId, req.getModel(), req.getVehicleYear());
            if (!modelIds.isEmpty()) { // never cache a failed lookup
                modelIdsCache.put(lookupKey, modelIds);
            }
        }
        if (modelIds.isEmpty()) {
            log.warn("[TECDOC] Model not found: {} {} ({})",
                    req.getBrand(), req.getModel(), req.getVehicleYear());
            return List.of();
        }

        List<Integer> vehicleIds = vehicleIdsCache.get(lookupKey);
        if (vehicleIds == null) {
            vehicleIds = findVehicleIds(modelIds, req.getVehicleYear());
            if (!vehicleIds.isEmpty()) { // never cache a failed lookup
                vehicleIdsCache.put(lookupKey, vehicleIds);
            }
        }
        if (vehicleIds.isEmpty()) {
            log.warn("[TECDOC] No vehicle variant found for model IDs: {}", modelIds);
            return List.of();
        }

        List<String> queryTokens = tokens(req.getName(), true);
        log.info("[TECDOC] Query tokens: {}", queryTokens);
        if (queryTokens.isEmpty()) {
            return List.of();
        }

        Map<Long, TecDocPartDTO> uniqueParts = new LinkedHashMap<>();
        boolean sampleLogged = false;

        for (Integer vehicleId : vehicleIds) {
            // Product categories can differ between variants: resolve them per vehicle.
            List<Integer> productIds = resolveProductIds(vehicleId, queryTokens);
            if (productIds.isEmpty()) {
                log.warn("[TECDOC] No matching product for vehicleId={} (tokens {})",
                        vehicleId, queryTokens);
                continue;
            }

            int categoriesWithArticles = 0;
            for (Integer productId : productIds) {
                if (categoriesWithArticles >= maxCategories) {
                    break; // fallback categories are only tried while nothing was found
                }

                List<JsonNode> articles = getAllPages(
                        page -> safeGet(uri -> uri
                                .path("/articles/list-by-product/type-id/{typeId}/vehicle-id/{vehicleId}/product-id/{productId}/lang-id/{langId}")
                                .queryParam("page", page)
                                .queryParam("perPage", PER_PAGE)
                                .build(typeId, vehicleId, productId, langId)),
                        ARTICLE_MAX_PAGES, "articles", "data");

                if (!sampleLogged && !articles.isEmpty()) {
                    // Shows the real article fields (useful to filter left / right later)
                    log.info("[TECDOC] Article sample: {}", articles.get(0));
                    sampleLogged = true;
                }

                if (!articles.isEmpty()) {
                    categoriesWithArticles++;
                }

                for (JsonNode article : articles) {
                    TecDocPartDTO part = toPart(article);
                    if (part.getArticleId() != null) {
                        uniqueParts.putIfAbsent(part.getArticleId(), part);
                    }
                }
            }
        }

        log.info("[TECDOC] Total unique articles before ranking: {}", uniqueParts.size());

        return rank(uniqueParts.values(), queryTokens, null, req.getName());
    }

    // ------------------------------------------------------------------ relevance ranking

    /**
     * Sorts parts by relevance score (bestt first).
     * Ties are broken by preferred supplier, then by the original API order (stable sort).
     */
    private List<TecDocPartDTO> rank(Collection<TecDocPartDTO> parts,
                                     List<String> queryTokens,
                                     String reference,
                                     String requestedName) {
        record Ranked(TecDocPartDTO part, int score) {}

        List<Ranked> ranked = new ArrayList<>();
        for (TecDocPartDTO part : parts) {
            ranked.add(new Ranked(part, relevanceScore(part, queryTokens, reference, requestedName)));
        }

        ranked.sort(Comparator.comparingInt(Ranked::score).reversed()
                .thenComparingInt(r -> supplierRank(r.part().getSupplierName())));

        ranked.forEach(r -> log.debug("[TECDOC] Ranked: {} {} '{}' -> score={}",
                r.part().getSupplierName(), r.part().getArticleNo(),
                r.part().getProductName(), r.score()));

        return new ArrayList<>(ranked.stream().map(Ranked::part).toList());
    }

    /**
     * Relevance of one article:
     * - article number vs requested reference: exact 1000, prefix 500, contains 200
     * - product name vs query tokens: coverage (0-100) minus a small penalty per extra word,
     *   plus a bonus when every query word is present
     * - mounting side (left/right, front/rear) when the requested name specifies one
     */
    private int relevanceScore(TecDocPartDTO part, List<String> queryTokens,
                               String reference, String requestedName) {
        int score = 0;

        if (StringUtils.hasText(reference)) {
            String wanted = alphaNum(reference);
            String actual = alphaNum(part.getArticleNo());
            if (!wanted.isEmpty() && !actual.isEmpty()) {
                if (actual.equals(wanted)) {
                    score += 1000;
                } else if (actual.startsWith(wanted)) {
                    score += 500;
                } else if (actual.contains(wanted)) {
                    score += 200;
                }
            }
        }

        if (queryTokens != null && !queryTokens.isEmpty()
                && StringUtils.hasText(part.getProductName())) {
            int[] s = scoreName(queryTokens, part.getProductName());
            score += s[0] * 100 / queryTokens.size() - Math.min(s[1], 10) * 3;

            // Bonus when every requested word is present.
            if (s[0] == queryTokens.size()) {
                score += 15;
                // Exact name: no extra word in the article name.
                if (s[1] == 0) {
                    score += 20;
                }
            }
        }

        score += positionScore(requestedName, part.getProductName());

        return score;
    }

    /** +25 per matching side word, -15 when the requested side is missing from the article name. */
    private int positionScore(String requested, String candidate) {
        if (!StringUtils.hasText(requested) || !StringUtils.hasText(candidate)) {
            return 0;
        }

        String q = normalize(requested);
        String c = normalize(candidate);
        int score = 0;

        String[][] groups = {
                {"gauche", "left"},
                {"droite", "droit", "right"},
                {"avant", "front"},
                {"arriere", "rear"}
        };

        for (String[] group : groups) {
            boolean requestedPosition = containsAny(q, group);
            boolean candidatePosition = containsAny(c, group);

            if (requestedPosition && candidatePosition) {
                score += 25;
            } else if (requestedPosition) {
                score -= 15;
            }
        }

        return score;
    }

    private boolean containsAny(String text, String[] words) {
        String normalized = " " + text.replaceAll("[^a-z0-9]+", " ") + " ";
        for (String word : words) {
            if (normalized.contains(" " + word + " ")) {
                return true;
            }
        }
        return false;
    }

    private String alphaNum(String value) {
        return normalize(value).replaceAll("[^a-z0-9]", "");
    }

    /** 0 = first preferred supplier ... MAX_VALUE = not listed (the sort is stable, API order is kept). */
    private int supplierRank(String supplierName) {
        String s = normalize(supplierName);
        for (int i = 0; i < preferredSuppliers.size(); i++) {
            if (s.equals(preferredSuppliers.get(i))) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------ dynamic product resolution

    /** Matches the query against the product names of this vehicle, in every search language. */
    private List<Integer> resolveProductIds(int vehicleId, List<String> queryTokens) {
        // Each language costs many paginated calls: start with the main language only and
        // add the next one only if no category fully matches the query yet.
        List<Integer> langs = searchLangIds();
        for (int i = 1; i <= langs.size(); i++) {
            boolean last = i == langs.size();
            List<Integer> ids = resolveProductIds(
                    vehicleId, queryTokens, langs.subList(0, i), last ? 0.5 : 1.0);
            if (!ids.isEmpty()) {
                return ids;
            }
        }
        return List.of();
    }

    private List<Integer> resolveProductIds(int vehicleId, List<String> queryTokens,
                                            List<Integer> langs, double minCoverage) {
        Map<Integer, List<String>> namesByProduct = new LinkedHashMap<>();
        for (int lang : langs) {
            loadVehicleProducts(vehicleId, lang).forEach((id, name) ->
                    namesByProduct.computeIfAbsent(id, k -> new ArrayList<>()).add(name));
        }

        record Scored(int productId, double coverage, int extra, String name) {}
        List<Scored> scored = new ArrayList<>();

        for (Map.Entry<Integer, List<String>> entry : namesByProduct.entrySet()) {
            double bestCoverage = 0;
            int bestExtra = Integer.MAX_VALUE;
            String bestName = null;

            for (String name : entry.getValue()) {
                int[] s = scoreName(queryTokens, name);
                double coverage = (double) s[0] / queryTokens.size();
                if (coverage > bestCoverage || (coverage == bestCoverage && s[1] < bestExtra)) {
                    bestCoverage = coverage;
                    bestExtra = s[1];
                    bestName = name;
                }
            }
            if (bestCoverage > 0) {
                scored.add(new Scored(entry.getKey(), bestCoverage, bestExtra, bestName));
            }
        }

        double top = scored.stream().mapToDouble(Scored::coverage).max().orElse(0);
        if (top < minCoverage) {
            return List.of();
        }

        List<Scored> selected = scored.stream()
                .filter(s -> s.coverage() == top)
                .sorted(Comparator.comparingInt(Scored::extra))
                .limit(maxCategories + CATEGORY_FALLBACKS)
                .toList();

        selected.forEach(s -> log.info("[TECDOC] Product match: {} (productId={}, extraWords={})",
                s.name(), s.productId(), s.extra()));
        return selected.stream().map(Scored::productId).toList();
    }

    /** Returns {matchedQueryTokens, extraNameTokens}. */
    private int[] scoreName(List<String> queryTokens, String name) {
        List<String> nameTokens = tokens(name, false);
        int matched = 0;
        for (String q : queryTokens) {
            if (nameTokens.stream().anyMatch(n -> tokenMatches(q, n))) {
                matched++;
            }
        }
        int extra = (int) nameTokens.stream()
                .filter(n -> queryTokens.stream().noneMatch(q -> tokenMatches(q, n)))
                .count();
        return new int[]{matched, extra};
    }

    private List<String> tokens(String text, boolean dropPosition) {
        List<String> out = new ArrayList<>();
        for (String t : normalize(text).split("[^a-z0-9]+")) {
            if (t.isEmpty() || STOP_WORDS.contains(t)) {
                continue;
            }
            if (dropPosition && POSITION_WORDS.contains(t)) {
                continue;
            }
            out.add(stem(t));
        }
        return out;
    }

    /** Light plural stripping: plaquettes -> plaquette, pads -> pad. */
    private String stem(String t) {
        return (t.length() > 3 && (t.endsWith("s") || t.endsWith("x")))
                ? t.substring(0, t.length() - 1) : t;
    }

    private boolean tokenMatches(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        return a.length() >= 5 && b.length() >= 5 && (a.startsWith(b) || b.startsWith(a));
    }

    /** Product names (productId -> name) available for a vehicle in one language. Cached. */
    private Map<Integer, String> loadVehicleProducts(int vehicleId, int lang) {
        String key = vehicleId + ":" + lang;
        Map<Integer, String> cached = vehicleProductCache.get(key);
        if (cached != null) {
            return cached;
        }

        Map<Integer, String> products = new LinkedHashMap<>();
        for (int page = 1; page <= PRODUCT_MAX_PAGES; page++) {
            int currentPage = page;
            JsonNode root = safeGet(uri -> uri
                    .path("/category/type-id/{typeId}/list-products-names-with-category")
                    .queryParam("vehicleId", vehicleId)
                    .queryParam("langId", lang)
                    .queryParam("page", currentPage)
                    .queryParam("perPage", PRODUCT_PER_PAGE)
                    .build(typeId));

            int before = products.size();
            int seen = collectProductNames(root, products);
            if (seen == 0 || products.size() == before) {
                break;
            }
            if (seen < PRODUCT_PER_PAGE) { // partial page = last page: skip the extra empty request
                break;
            }
            pause(PRODUCT_PAGE_DELAY_MS);
        }

        log.info("[TECDOC] vehicleId={} lang={} -> {} products loaded", vehicleId, lang, products.size());

        if (!products.isEmpty()) { // never cache a failed (429) lookup
            vehicleProductCache.put(key, products);
        }
        return products;
    }

    private int collectProductNames(JsonNode node, Map<Integer, String> out) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return 0;
        }

        int count = 0;
        if (node.isObject() && node.hasNonNull("productId")) {
            count++;
            Integer productId = integer(node, "productId");
            String name = text(node, "productName", "name");
            if (productId != null && StringUtils.hasText(name)) {
                out.putIfAbsent(productId, name);
            }
        }
        if (node.isContainer()) {
            for (JsonNode child : node) {
                count += collectProductNames(child, out);
            }
        }
        return count;
    }

    /** langIds for the configured codes (en, fra...), resolved once from /languages/list. */
    private List<Integer> searchLangIds() {
        List<Integer> ids = searchLangIds;
        if (ids != null) {
            return ids;
        }

        synchronized (this) {
            if (searchLangIds != null) {
                return searchLangIds;
            }

            Set<Integer> found = new LinkedHashSet<>();

            JsonNode root = safeGet(uri -> uri.path("/languages/list").build());
            List<JsonNode> languages = new ArrayList<>();
            array(root, "languages", "data").forEach(languages::add);

            if (!languages.isEmpty()) {
                log.info("[TECDOC] Language sample: {}", languages.get(0));
            }

            // Follow the configured order (first code is tried first); the main language comes last.
            for (String code : searchLanguageCodes) {
                for (JsonNode language : languages) {
                    Integer id = integer(language, "lngId", "langId", "languageId", "id");
                    if (id != null && hasLanguageCode(language, code)) {
                        found.add(id);
                    }
                }
            }
            found.add(langId);

            log.info("[TECDOC] Search langIds: {} (codes={})", found, searchLanguageCodes);

            List<Integer> result = List.copyOf(found);
            if (!languages.isEmpty()) { // keep retrying if /languages/list failed
                searchLangIds = result;
            }
            return result;
        }
    }

    private boolean hasLanguageCode(JsonNode language, String code) {
        for (Map.Entry<String, JsonNode> field : language.properties()) {
            JsonNode value = field.getValue();
            if (value != null && value.isString()
                    && code.equals(value.asString("").trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ manufacturer / model / vehicle lookups


    private int manufacturerMatchScore(String requested, String candidate) {

        String q = normalizeBrand(requested);
        String c = normalizeBrand(candidate);

        if (q.isEmpty() || c.isEmpty()) {
            return 0;
        }

        // Exact normalized match.
        if (q.equals(c)) {
            return 100;
        }

        // Ignore legal company suffixes such as AG, GmbH, Ltd.
        String qClean = removeLegalSuffixes(q);
        String cClean = removeLegalSuffixes(c);

        if (qClean.equals(cClean)) {
            return 98;
        }

        String qCompact = qClean.replace(" ", "");
        String cCompact = cClean.replace(" ", "");

        // Match abbreviations formed from multiple words.
        if (qCompact.equals(acronym(cClean))
                || cCompact.equals(acronym(qClean))) {
            return 94;
        }

        // Token equality, ignoring token order.
        Set<String> qTokens = new LinkedHashSet<>(
                List.of(qClean.split("\\s+"))
        );

        Set<String> cTokens = new LinkedHashSet<>(
                List.of(cClean.split("\\s+"))
        );

        if (!qTokens.isEmpty() && qTokens.equals(cTokens)) {
            return 96;
        }

        // Approximate match for spelling mistakes.
        int maxLength = Math.max(qCompact.length(), cCompact.length());

        if (maxLength == 0) {
            return 0;
        }

        int distance = levenshtein(qCompact, cCompact);

        double similarity = 1.0 -
                ((double) distance / maxLength);

        if (similarity >= 0.90) {
            return 91;
        }

        if (similarity >= 0.82) {
            return 80;
        }

        return 0;
    }

    private String normalizeBrand(String value) {
        if (value == null) {
            return "";
        }

        return normalize(value)
                .replaceAll("[^a-z0-9]+", " ")
                .trim()
                .replaceAll("\\s+"," ");
    }

    private String removeLegalSuffixes(String value) {

        Set<String> suffixes = Set.of(
                "ag", "gmbh", "se",
                "ltd", "limited", "inc",
                "llc", "plc", "bv",
                "nv", "kg", "ab",
                "oy", "as"
        );

        List<String> tokens = new ArrayList<>(
                List.of(value.split("\\s+"))
        );

        while (tokens.size() > 1
                && suffixes.contains(tokens.get(tokens.size() - 1))) {
            tokens.remove(tokens.size() - 1);
        }

        return String.join(" ", tokens);
    }

    private String acronym(String value) {

        StringBuilder result = new StringBuilder();

        for (String token : value.split("\\s+")) {
            if (!token.isEmpty()) {
                result.append(token.charAt(0));
            }
        }

        return result.toString();
    }

    private Integer findManufacturerId(String brand) {
        String cacheKey = normalizeBrand(brand);
        Integer cachedId = manufacturerIdCache.get(cacheKey);
        if (cachedId != null) {
            return cachedId;
        }

        JsonNode root = get(uri -> uri
                .path("/manufacturers/list/type-id/{typeId}")
                .build(typeId));

        List<JsonNode> manufacturers = new ArrayList<>();
        array(root, "manufacturers", "data").forEach(manufacturers::add);

        if (manufacturers.isEmpty()) {
            log.warn("[TECDOC] Manufacturer list is empty: {}", root);
            return null;
        }
        log.info("[TECDOC] Manufacturer sample: {}", manufacturers.get(0));

        Map<Integer, Integer> scoreById = new LinkedHashMap<>();
        Map<Integer, String> nameById = new LinkedHashMap<>();

        for (JsonNode m : manufacturers) {
            Integer id = integer(m, "manufacturerId", "id");
            if (id == null) {
                continue;
            }
            // compare every text field of the node, not only the first non-empty one
            for (Map.Entry<String, JsonNode> field : m.properties()) {
                JsonNode value = field.getValue();
                if (value == null || !value.isString()) {
                    continue;
                }
                String candidate = value.asString("");
                int score = brandScore(brand, candidate);
                if (score > scoreById.getOrDefault(id, 0)) {
                    scoreById.put(id, score);
                    nameById.put(id, candidate);
                }
            }
        }

        int best = scoreById.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (best < 88) {
            log.warn("[TECDOC] Manufacturer not found: {} (best score={})", brand, best);
            return null;
        }

        List<Integer> top = scoreById.entrySet().stream()
                .filter(e -> e.getValue() == best)
                .map(Map.Entry::getKey)
                .toList();

        if (top.size() > 1 && best < 100) {
            log.warn("[TECDOC] Ambiguous manufacturer '{}': {}", brand,
                    top.stream().map(nameById::get).toList());
            return null;
        }

        log.info("[TECDOC] Manufacturer matched: '{}' -> '{}' (ID={}, score={})",
                brand, nameById.get(top.get(0)), top.get(0), best);
        manufacturerIdCache.put(cacheKey, top.get(0));
        return top.get(0);
    }

    private int brandScore(String requested, String candidate) {
        String q = normalize(requested).replaceAll("[^a-z0-9]", "");
        String c = normalize(candidate).replaceAll("[^a-z0-9]", "");
        if (q.isEmpty() || c.isEmpty()) {
            return 0;
        }
        if (q.equals(c)) {
            return 100;
        }
        // "volkswagen" vs "volkswagenag"
        if (Math.min(q.length(), c.length()) >= 4 && (q.startsWith(c) || c.startsWith(q))) {
            return 95;
        }
        // abbreviation: "vw" -> "volkswagen", "bmw" -> "bayerischemotorenwerke"
        String shorter = q.length() <= c.length() ? q : c;
        String longer = q.length() <= c.length() ? c : q;
        if (shorter.length() >= 2 && shorter.length() <= 4
                && longer.length() > shorter.length()
                && shorter.charAt(0) == longer.charAt(0)
                && isSubsequence(shorter, longer)) {
            return 90;
        }
        // typos: "volkswagn" -> "volkswagen"
        int max = Math.max(q.length(), c.length());
        if (max >= 5 && 1.0 - (double) levenshtein(q, c) / max >= 0.85) {
            return 88;
        }
        return 0;
    }

    private boolean isSubsequence(String small, String big) {
        int i = 0;
        for (int j = 0; j < big.length() && i < small.length(); j++) {
            if (small.charAt(i) == big.charAt(j)) {
                i++;
            }
        }
        return i == small.length();
    }

    private int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    private List<Integer> findModelIds(int manufacturerId, String model, Integer requestedYear) {
        List<JsonNode> models = getAllPages(
                page -> get(uri -> uri
                        .path("/models/list/type-id/{typeId}/manufacturer-id/{manufacturerId}/lang-id/{langId}/country-filter-id/{countryFilterId}")
                        .queryParam("page", page)
                        .queryParam("perPage", PER_PAGE)
                        .build(typeId, manufacturerId, langId, countryFilterId)),
                MODEL_MAX_PAGES, "models", "data");

        String wanted = normalize(model);
        Set<String> requestedTokens = new LinkedHashSet<>(Arrays.asList(wanted.split("[^a-z0-9]+")));
        requestedTokens.removeIf(String::isBlank);

        boolean wantsDerivative = MODEL_DERIVATIVE.matcher(wanted).find();

        // modelId -> production start year
        Map<Integer, Integer> candidates = new LinkedHashMap<>();

        for (JsonNode modelNode : models) {
            String originalName = text(modelNode, "modelName", "name");
            String name = normalize(originalName);
            Integer id = integer(modelNode, "modelId", "id");

            if (id == null || name.isEmpty()) {
                continue;
            }

            // every requested word must be a whole word of the model name
            Set<String> modelTokens = new LinkedHashSet<>(Arrays.asList(name.split("[^a-z0-9]+")));
            if (!modelTokens.containsAll(requestedTokens)) {
                continue;
            }

            // generic request ("Golf"): drop Variant, Sportsvan, Alltrack, Convertible...
            if (!wantsDerivative && MODEL_DERIVATIVE.matcher(name).find()) {
                log.debug("[TECDOC] Excluded derivative model: {}", originalName);
                continue;
            }

            Integer fromYear = year(text(modelNode, "modelYearFrom"));
            Integer toYear = year(text(modelNode, "modelYearTo"));

            if (!inRange(fromYear, toYear, requestedYear)) {
                continue;
            }

            candidates.put(id, fromYear == null ? 0 : fromYear);
            log.info("[TECDOC] Model candidate: {} | ID={} | From={} | To={}",
                    originalName, id, fromYear, toYear);
        }

        // newest generation, computed only after the derivatives are removed
        if (requestedYear != null && !wantsDerivative && !candidates.isEmpty()) {
            int newest = Collections.max(candidates.values());
            candidates.values().removeIf(from -> from < newest);
        }

        log.info("[TECDOC] Selected model IDs: {}", candidates.keySet());
        return new ArrayList<>(candidates.keySet());
    }

    private List<Integer> findVehicleIds(List<Integer> modelIds, Integer requestedYear) {
        Set<Integer> ids = new LinkedHashSet<>();

        for (Integer modelId : modelIds) {
            try {
                // list-vehicles-id returns the real vehicle IDs; list-vehicles-types is the fallback.
                List<JsonNode> variants = new ArrayList<>();
                for (String path : List.of(
                        "/types/type-id/{typeId}/list-vehicles-id/{modelId}/lang-id/{langId}/country-filter-id/{countryFilterId}",
                        "/types/type-id/{typeId}/list-vehicles-types/{modelId}/lang-id/{langId}/country-filter-id/{countryFilterId}")) {

                    variants = getAllPages(
                            page -> safeGet(uri -> uri
                                    .path(path)
                                    .queryParam("page", page)
                                    .queryParam("perPage", PER_PAGE)
                                    .build(typeId, modelId, langId, countryFilterId)),
                            VEHICLE_MAX_PAGES,
                            all -> enoughVehicles(all, requestedYear, maxVehicles - ids.size()),
                            "modelTypes", "vehicles", "types", "data");

                    if (!variants.isEmpty()) {
                        break;
                    }
                }

                if (!variants.isEmpty()) {
                    log.info("[TECDOC] Variant sample (model={}): {}", modelId, variants.get(0));
                }

                for (JsonNode variant : variants) {
                    Integer vehicleId = integer(variant, "vehicleId", "carId", "id");
                    if (vehicleId == null) {
                        continue;
                    }

                    Integer fromYear = year(text(variant,
                            "constructionIntervalStart", "vehicleYearFrom", "yearFrom"));
                    Integer toYear = year(text(variant,
                            "constructionIntervalEnd", "vehicleYearTo", "yearTo"));

                    if (inRange(fromYear, toYear, requestedYear)) {
                        ids.add(vehicleId);
                    }
                }
            } catch (Exception e) {
                log.warn("[TECDOC] Vehicle variants failed (model={}): {}",
                        modelId, e.getMessage());
            }

            if (ids.size() >= maxVehicles) {
                break;
            }
        }

        return ids.stream().limit(maxVehicles).toList();
    }

    // ------------------------------------------------------------------ article images

    private void enrichImages(TecDocPartDTO part) {
        if (part == null || part.getArticleId() == null) {
            return;
        }

        Set<String> images = new LinkedHashSet<>();
        if (part.getImages() != null) {
            for (String existing : part.getImages()) {
                if (StringUtils.hasText(existing)) {
                    images.add(existing.trim());
                }
            }
        }

        List<JsonNode> mediaItems = getAllPages(
                page -> safeGet(uri -> uri
                        .path("/articles/article-all-media-info")
                        .queryParam("articleId", part.getArticleId())
                        .queryParam("langId", langId)
                        .queryParam("page", page)
                        .queryParam("perPage", PER_PAGE)
                        .build()),
                MEDIA_MAX_PAGES,
                "articleImages", "images", "media", "mediaFiles", "data");

        // Per media item, the first real image field wins (fields are listed bestt resolution first).
        String[] imageFields = {
                "imageLink800", "imageLink400", "imageLink200", "imageLink100",
                "imageLink", "imageUrl", "imageURL", "url", "s3image"
        };

        if (!mediaItems.isEmpty()) {
            log.debug("[TECDOC] Media sample: {}", mediaItems.get(0));
        }

        for (JsonNode media : mediaItems) {
            if (media == null || media.isNull()) {
                continue;
            }

            if (media.isString()) {
                String url = media.asString("");
                if (StringUtils.hasText(url) && isImage(url)) {
                    images.add(url.trim());
                }
                continue;
            }

            for (String field : imageFields) {
                String url = text(media, field);
                if (StringUtils.hasText(url) && isImage(url)) {
                    images.add(url.trim());
                    break;
                }
            }
        }

        // Keep the best images (highest resolution first), at most maxImages, without returning
        // the same file twice. The sort is stable: ties keep insertion order.
        Map<String, String> bestByFile = new LinkedHashMap<>();
        images.stream()
                .filter(StringUtils::hasText)
                .filter(this::isImage)
                .sorted(Comparator.comparingInt(this::imageQualityRank))
                .forEach(url -> bestByFile.putIfAbsent(fileKey(url), url));

        List<String> selected = bestByFile.values().stream().limit(maxImages).toList();
        part.setImages(new ArrayList<>(selected));

        log.debug("[TECDOC] articleId={} -> {} image(s) kept", part.getArticleId(), selected.size());
    }

    /** Resolution marker as a standalone number in the URL (not inside a longer ID). */
    private static final Pattern RES_800 = Pattern.compile("(?<!\\d)800(?!\\d)");
    private static final Pattern RES_400 = Pattern.compile("(?<!\\d)400(?!\\d)");
    private static final Pattern RES_200 = Pattern.compile("(?<!\\d)200(?!\\d)");
    private static final Pattern RES_100 = Pattern.compile("(?<!\\d)100(?!\\d)");

    /** 0 = best. Heuristic based on the URL text: it does not guarantee the real pixel size. */
    private int imageQualityRank(String url) {
        String value = url.toLowerCase(Locale.ROOT);
        if (RES_800.matcher(value).find()) return 0;
        if (RES_400.matcher(value).find()) return 1;
        if (RES_200.matcher(value).find()) return 2;
        if (RES_100.matcher(value).find()) return 3;
        return 4;
    }

    /** File name (no query string) used to avoid returning the same picture twice. */
    private String fileKey(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        int query = u.indexOf('?');
        if (query > 0) {
            u = u.substring(0, query);
        }
        String last = u.substring(u.lastIndexOf('/') + 1);
        // Extensionless CDN URLs: the last segment is not a real file name, so use the full URL.
        return last.contains(".") ? last : u;
    }

    private boolean isImage(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        int query = u.indexOf('?');
        if (query > 0) {
            u = u.substring(0, query);
        }
        String path = u;
        if (IMAGE_EXTENSIONS.stream().anyMatch(path::endsWith)) {
            return true;
        }
        // No extension at all (e.g. CDN URLs): accept. Documents (.pdf...) have one and stay rejected.
        String last = path.substring(path.lastIndexOf('/') + 1);
        return !last.isEmpty() && !last.contains(".");
    }

    // ------------------------------------------------------------------ article JSON -> DTO

    private TecDocPartDTO toPart(JsonNode article) {
        List<String> images = new ArrayList<>();
        String imageUrl = text(article,
                "imageLink800", "imageLink400", "imageLink200", "imageLink100",
                "s3image", "imageLink", "imageUrl", "articleImage");

        if (StringUtils.hasText(imageUrl) && isImage(imageUrl)) {
            images.add(imageUrl.trim());
        }

        return TecDocPartDTO.builder()
                .articleId(longVal(article, "articleId", "id"))
                .articleNo(text(article, "articleNo", "articleNumber"))
                .supplierName(text(article, "supplierName", "brand"))
                .productName(text(article, "articleProductName", "productName", "name"))
                .images(images)
                .build();
    }

    private void collect(Map<Long, TecDocPartDTO> out, JsonNode root) {
        for (JsonNode article : array(root, "articles", "data")) {
            TecDocPartDTO part = toPart(article);
            if (part.getArticleId() != null) {
                out.putIfAbsent(part.getArticleId(), part);
            }
        }
    }

    // ------------------------------------------------------------------ HTTP + JSON helpers

    private JsonNode get(Function<UriBuilder, URI> uriFunction) {
        apiCalls.incrementAndGet();
        JsonNode response = client.get()
                .uri(uriFunction)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block(REQUEST_TIMEOUT);

        return response == null ? MissingNode.getInstance() : response;
    }

    /** A failed optional lookup returns MissingNode instead of stopping the full search. Retries once on 429. */
    private JsonNode safeGet(Function<UriBuilder, URI> uriFunction) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                return get(uriFunction);
            } catch (WebClientResponseException.TooManyRequests e) {
                log.warn("[TECDOC] 429 Too Many Requests (attempt {}/2)", attempt);
                pause(RETRY_DELAY_MS);
            } catch (Exception e) {
                log.warn("[TECDOC] Optional API request failed: {}", e.getMessage());
                return MissingNode.getInstance();
            }
        }
        return MissingNode.getInstance();
    }

    private void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<JsonNode> getAllPages(
            Function<Integer, JsonNode> pageFetcher,
            int maxPages,
            String... arrayKeys) {
        return getAllPages(pageFetcher, maxPages, all -> false, arrayKeys);
    }

    /** Same as above, but stops requesting pages once {@code enough} accepts the items collected so far. */
    private List<JsonNode> getAllPages(
            Function<Integer, JsonNode> pageFetcher,
            int maxPages,
            Predicate<List<JsonNode>> enough,
            String... arrayKeys) {

        List<JsonNode> all = new ArrayList<>();

        for (int page = 1; page <= maxPages; page++) {
            List<JsonNode> pageItems = new ArrayList<>();
            array(pageFetcher.apply(page), arrayKeys).forEach(pageItems::add);
            all.addAll(pageItems);

            if (pageItems.size() < PER_PAGE || enough.test(all)) {
                break;
            }
        }

        return all;
    }

    /** True once the pages fetched so far hold at least {@code needed} in-range vehicles. */
    private boolean enoughVehicles(List<JsonNode> variants, Integer requestedYear, int needed) {
        int count = 0;
        for (JsonNode variant : variants) {
            if (integer(variant, "vehicleId", "carId", "id") == null) {
                continue;
            }
            Integer fromYear = year(text(variant,
                    "constructionIntervalStart", "vehicleYearFrom", "yearFrom"));
            Integer toYear = year(text(variant,
                    "constructionIntervalEnd", "vehicleYearTo", "yearTo"));
            if (inRange(fromYear, toYear, requestedYear)) {
                count++;
            }
        }
        return count >= needed;
    }

    /** Returns an array found under one of the expected response keys. */
    private Iterable<JsonNode> array(JsonNode root, String... keys) {
        if (root == null || root.isNull() || root.isMissingNode()) {
            return List.of();
        }
        if (root.isArray()) {
            return root;
        }

        for (String key : keys) {
            JsonNode value = root.get(key);
            if (value != null && value.isArray()) {
                return value;
            }
        }

        return List.of();
    }

    /** Reads scalar JSON values using the Jackson 3 API. */
    private String text(JsonNode node, String... keys) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }

        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value == null || value.isNull() || value.isMissingNode() || value.isContainer()) {
                continue;
            }

            String result = value.asString("");
            if (StringUtils.hasText(result)) {
                return result.trim();
            }
        }

        return null;
    }

    private Integer integer(JsonNode node, String... keys) {
        String value = text(node, keys);
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long longVal(JsonNode node, String... keys) {
        String value = text(node, keys);
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer year(String date) {
        if (!StringUtils.hasText(date) || date.length() < 4) {
            return null;
        }
        try {
            return Integer.valueOf(date.substring(0, 4));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean inRange(Integer fromYear, Integer toYear, Integer requestedYear) {
        if (requestedYear == null) {
            return true;
        }
        return (fromYear == null || requestedYear >= fromYear)
                && (toYear == null || requestedYear <= toYear);
    }

    private String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }
}