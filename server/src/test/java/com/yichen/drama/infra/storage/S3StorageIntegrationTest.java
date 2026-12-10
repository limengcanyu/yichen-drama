package com.yichen.drama.infra.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实对象存储往返验证（默认不跑）：
 * ./mvnw test -Dyc.it.storage=true -Dtest=S3StorageIntegrationTest
 * 需要本地 compose 已启动 RustFS。
 */
@EnabledIfSystemProperty(named = "yc.it.storage", matches = "true")
class S3StorageIntegrationTest {

    private static final String BUCKET = "yichen-drama-it";
    private static final String KEY = "drama/1/ep1/src/it-sample.mp4";
    private static final String CT = "video/mp4";

    private final StorageProperties props = props();
    private final S3Client client = S3Client.builder()
            .endpointOverride(URI.create(props.getEndpoint()))
            .region(Region.of(props.getRegion()))
            .credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey())))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
    private final S3Presigner presigner = S3Presigner.builder()
            .endpointOverride(URI.create(props.getEndpoint()))
            .region(Region.of(props.getRegion()))
            .credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey())))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
    private final ObjectStorage storage = new S3Storage(client, presigner, props);

    @Test
    @DisplayName("直传往返：签 PUT → 上传 → head 校验 → 签 GET → 读回 → 删除")
    void presignedRoundTrip_shouldWork() throws Exception {
        ensureBucket();

        byte[] payload = "yichen-drama-p0-p1-check".getBytes(StandardCharsets.UTF_8);
        String putUrl = storage.presignPut(KEY, CT, Duration.ofMinutes(15));

        HttpResponse<Void> put = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(putUrl))
                        .header("Content-Type", CT)
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(payload))
                        .build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(put.statusCode()).isEqualTo(200);

        assertThat(storage.exists(KEY)).isTrue();
        assertThat(storage.size(KEY)).isEqualTo(payload.length);

        String getUrl = storage.presignGet(KEY, Duration.ofMinutes(15));
        HttpResponse<byte[]> get = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(getUrl)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(get.statusCode()).isEqualTo(200);
        assertThat(get.body()).isEqualTo(payload);

        storage.delete(KEY);
        assertThat(storage.exists(KEY)).isFalse();
    }

    @Test
    @DisplayName("签名绑定的 Content-Type 不一致时上传被拒绝")
    void presignPut_shouldRejectWrongContentType() throws Exception {
        ensureBucket();
        String putUrl = storage.presignPut(KEY + ".mismatch", CT, Duration.ofMinutes(5));

        HttpResponse<Void> put = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(putUrl))
                        .header("Content-Type", "text/plain")
                        .PUT(HttpRequest.BodyPublishers.ofString("x"))
                        .build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(put.statusCode()).isNotEqualTo(200);
    }

    private void ensureBucket() {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(BUCKET).build());
        } catch (RuntimeException e) {
            client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        }
    }

    private static StorageProperties props() {
        StorageProperties p = new StorageProperties();
        p.setEndpoint(System.getProperty("yc.it.storage.endpoint", "http://127.0.0.1:19000"));
        p.setRegion("us-east-1");
        p.setAccessKey(System.getProperty("yc.it.storage.accessKey", "ycadmin"));
        p.setSecretKey(System.getProperty("yc.it.storage.secretKey", "yichen-drama-dev-secret"));
        p.setBucket(BUCKET);
        p.setPathStyle(true);
        return p;
    }
}