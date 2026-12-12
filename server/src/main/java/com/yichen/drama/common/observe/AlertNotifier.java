package com.yichen.drama.common.observe;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 告警出口：日志一定写，webhook 配了才推。
 * 推送失败只降级为 WARN——告警通道本身不能成为新的故障点。
 */
@Component
public class AlertNotifier {

    private static final Logger log = LoggerFactory.getLogger(AlertNotifier.class);

    private final ObserveProperties props;
    private final HttpClient client;

    public AlertNotifier(ObserveProperties props) {
        this.props = props;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    }

    public void notify(List<Alert> alerts) {
        for (Alert alert : alerts) {
            if (Alert.LEVEL_CRITICAL.equals(alert.level())) {
                log.error("[alert][{}] {}", alert.code(), alert.message());
            } else {
                log.warn("[alert][{}] {}", alert.code(), alert.message());
            }
        }
        String webhook = props.getAlertWebhook();
        if (webhook == null || webhook.isBlank() || alerts.isEmpty()) {
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(webhook))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(toJson(alerts), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                log.warn("alert webhook responded {}", resp.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("alert webhook failed: {}", e.toString());
        }
    }

    private String toJson(List<Alert> alerts) {
        String body = alerts.stream()
                .map(a -> "{\"code\":\"%s\",\"level\":\"%s\",\"message\":\"%s\"}"
                        .formatted(escape(a.code()), escape(a.level()), escape(a.message())))
                .collect(Collectors.joining(","));
        return "{\"app\":\"yichen-drama\",\"alerts\":[" + body + "]}";
    }

    private String escape(String raw) {
        return raw.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
}