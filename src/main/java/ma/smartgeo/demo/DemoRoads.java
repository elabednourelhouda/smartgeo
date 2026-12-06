package ma.smartgeo.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Demo data only: the real road between 2 places (public OSRM server), so the demo GPS points
 * are on real streets. Without internet: a straight line.
 */
final class DemoRoads {

    private static final Logger log = LoggerFactory.getLogger(DemoRoads.class);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Pattern GEOMETRY = Pattern.compile("\"geometry\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private DemoRoads() {
    }

    /** Points [lat, lng] along the road from → to (at least the 2 ends). */
    static List<double[]> between(double[] from, double[] to) {
        String url = String.format(Locale.ROOT,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=polyline",
                from[1], from[0], to[1], to[0]);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "SmartGeo-school-project")
                    .GET()
                    .build();
            String body = HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body();
            Matcher matcher = GEOMETRY.matcher(body);
            if (matcher.find()) {
                List<double[]> path = decode(matcher.group(1).replace("\\\\", "\\"));
                if (path.size() >= 2) return path;
            }
        } catch (IOException e) {
            log.info("OSRM unavailable for the demo data: straight lines instead.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return List.of(from, to);
    }

    /** Google "encoded polyline" (what OSRM sends) → [lat, lng] points. */
    static List<double[]> decode(String encoded) {
        List<double[]> points = new ArrayList<>();
        int index = 0;
        int lat = 0;
        int lng = 0;
        while (index < encoded.length()) {
            int[] next = nextValue(encoded, index);
            lat += next[0];
            next = nextValue(encoded, next[1]);
            lng += next[0];
            index = next[1];
            points.add(new double[]{lat / 1e5, lng / 1e5});
        }
        return points;
    }

    private static int[] nextValue(String text, int start) {
        int index = start;
        int result = 0;
        int shift = 0;
        int chunk;
        do {
            chunk = text.charAt(index++) - 63;
            result |= (chunk & 0x1f) << shift;
            shift += 5;
        } while (chunk >= 0x20);
        int value = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new int[]{value, index};
    }
}
