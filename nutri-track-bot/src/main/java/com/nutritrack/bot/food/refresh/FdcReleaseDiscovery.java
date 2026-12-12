package com.nutritrack.bot.food.refresh;

import com.nutritrack.bot.food.fdc.FdcDataset;
import com.nutritrack.bot.food.fdc.FdcReleaseName;
import com.nutritrack.bot.food.fdc.FdcSourceResolver;

import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the latest CSV release of every FDC dataset on the FDC download page.
 * <p>
 * The page lists the downloads as plain links
 * ({@code /fdc-datasets/FoodData_Central_<type>_csv_<date>.zip}), the current releases and older ones.
 * Per dataset the link with the newest date wins. Only links to {@code /fdc-datasets/} on the page's own
 * host are accepted, so a changed page cannot point the importer somewhere else. The "all data types"
 * zip and the JSON downloads are ignored.
 */
public final class FdcReleaseDiscovery {

    /** The page is about 0.2 MB; anything much bigger is not the page we expect. */
    private static final int MAX_PAGE_BYTES = 5 * 1024 * 1024;

    private static final Pattern LINK = Pattern.compile(
            "href\\s*=\\s*[\"']([^\"']*?" + FdcReleaseName.PATTERN.pattern() + ")[\"']", Pattern.CASE_INSENSITIVE);

    /**
     * @param url      absolute URL of the zip
     * @param fileName its last path segment, as the importer cache names the file
     */
    public record Release(FdcDataset dataset, String url, String fileName, String date) {
    }

    private final URI page;
    private final Duration timeout;
    private final HttpClient http;

    public FdcReleaseDiscovery(String pageUrl, Duration timeout) {
        this.page = URI.create(pageUrl);
        this.timeout = timeout;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(ProxySelector.getDefault())
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * Reads the download page.
     *
     * @return the latest release per dataset; datasets the page does not list are missing
     * @throws IOException when the page cannot be read
     */
    public Map<FdcDataset, Release> discover() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(page)
                .header("User-Agent", FdcSourceResolver.USER_AGENT)
                .header("Accept", "text/html")
                .timeout(timeout)
                .GET().build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new IOException("FDC download page " + page + " answered HTTP " + response.statusCode());
                }
                byte[] bytes = body.readNBytes(MAX_PAGE_BYTES + 1);
                if (bytes.length > MAX_PAGE_BYTES) {
                    throw new IOException("FDC download page " + page + " is larger than " + MAX_PAGE_BYTES + " bytes");
                }
                return parse(new String(bytes, StandardCharsets.UTF_8), response.uri());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading " + page, e);
        }
    }

    /**
     * @param html the download page
     * @param page its URL (links are resolved against it)
     */
    public static Map<FdcDataset, Release> parse(String html, URI page) {
        Map<FdcDataset, Release> latest = new EnumMap<>(FdcDataset.class);
        Matcher matcher = LINK.matcher(html);
        while (matcher.find()) {
            URI link;
            try {
                link = page.resolve(matcher.group(1).strip().replace(" ", "%20"));
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (!sameSiteDataset(page, link)) {
                continue;
            }
            String path = link.getPath();
            String fileName = path.substring(path.lastIndexOf('/') + 1);
            FdcReleaseName name = FdcReleaseName.parse(fileName).orElse(null);
            if (name == null) {
                continue;
            }
            Release found = new Release(name.dataset(), link.toString(), fileName, name.date());
            latest.merge(name.dataset(), found, (a, b) -> a.date().compareTo(b.date()) >= 0 ? a : b);
        }
        return latest;
    }

    private static boolean sameSiteDataset(URI page, URI link) {
        return link.getHost() != null && link.getHost().equalsIgnoreCase(page.getHost())
                && ("https".equalsIgnoreCase(link.getScheme()) || "http".equalsIgnoreCase(link.getScheme()))
                && link.getPath() != null && link.getPath().startsWith("/fdc-datasets/");
    }
}
