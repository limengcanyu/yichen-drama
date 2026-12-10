package com.yichen.drama.media.service;

import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.infra.storage.S3Storage;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.infra.storage.StorageProperties;
import com.yichen.drama.media.config.TranscodeProperties;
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
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 真转码链路（默认不跑）：
 * ./mvnw test -Dyc.it.transcode=true -Dtest=HlsTranscodeIntegrationTest
 * 需要 local compose 的 RustFS 已启动，且本机 PATH 上有 ffmpeg。
 */
@EnabledIfSystemProperty(named = "yc.it.transcode", matches = "true")
class HlsTranscodeIntegrationTest {

    private static final String BUCKET = "yichen-drama-it";
    private static final long DRAMA_ID = 9001;
    private static final int EPISODE_NO = 1;

    private final S3Client client;
    private final ObjectStorage storage;
    private final TranscodeProperties props = props();
    private final HlsTranscoder transcoder;

    HlsTranscodeIntegrationTest() {
        StorageProperties sp = storageProps();
        this.client = S3Client.builder()
                .endpointOverride(URI.create(sp.getEndpoint()))
                .region(Region.of(sp.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(sp.getAccessKey(), sp.getSecretKey())))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(URI.create(sp.getEndpoint()))
                .region(Region.of(sp.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(sp.getAccessKey(), sp.getSecretKey())))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
        this.storage = new S3Storage(client, presigner, sp);
        this.transcoder = new HlsTranscoder(props, storage);
    }

    @Test
    @DisplayName("测试片源 → 转码 → 上传 → master 与分片可读回")
    void transcodeAndUpload_shouldProducePlayableHls() throws Exception {
        assumeTrue(FfmpegExecutor.available(props.getFfmpegPath()), "ffmpeg 不可用，跳过");
        ensureBucket();
        cleanPrevious();

        Path work = Files.createTempDirectory("yc-transcode-it");
        Path sample = work.resolve("sample.mp4");
        try {
            FfmpegExecutor.execute(FfmpegExecutor.sampleCommand(props.getFfmpegPath(), sample, 4),
                    Duration.ofMinutes(2));
            assertThat(FfmpegExecutor.isFilePresent(sample)).isTrue();

            transcoder.transcodeAndUpload(DRAMA_ID, EPISODE_NO, sample);

            String masterKey = StorageKey.hlsMaster(DRAMA_ID, EPISODE_NO);
            assertThat(storage.exists(masterKey)).isTrue();
            String master = readBack(masterKey);
            assertThat(master).startsWith("#EXTM3U").contains("360p/index.m3u8");

            assertThat(storage.exists(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, "360p", "index.m3u8"))).isTrue();
            assertThat(storage.exists(StorageKey.hlsFile(DRAMA_ID, EPISODE_NO, "360p", "seg_000.ts"))).isTrue();

            long objects = countObjects();
            assertThat(objects).isGreaterThanOrEqualTo(3); // master + index + 至少一个分片
        } finally {
            cleanPrevious();
            deleteTree(work);
        }
    }

    private String readBack(String key) throws Exception {
        Path tmpDir = Files.createTempDirectory("yc-read");
        Path tmp = tmpDir.resolve("master.m3u8");
        try {
            storage.download(key, tmp);
            return Files.readString(tmp, StandardCharsets.UTF_8);
        } finally {
            deleteTree(tmpDir);
        }
    }

    private long countObjects() {
        return client.listObjectsV2(ListObjectsV2Request.builder()
                        .bucket(BUCKET)
                        .prefix("drama/" + DRAMA_ID + "/")
                        .build())
                .keyCount();
    }

    private void cleanPrevious() {
        client.listObjectsV2(ListObjectsV2Request.builder()
                        .bucket(BUCKET)
                        .prefix("drama/" + DRAMA_ID + "/")
                        .build())
                .contents()
                .forEach(o -> storage.delete(o.key()));
    }

    private void ensureBucket() {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(BUCKET).build());
        } catch (RuntimeException e) {
            client.createBucket(CreateBucketRequest.builder().bucket(BUCKET).build());
        }
    }

    private static void deleteTree(Path dir) {
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    private static TranscodeProperties props() {
        TranscodeProperties p = new TranscodeProperties();
        p.setFfmpegPath(System.getProperty("yc.it.ffmpeg", "ffmpeg"));
        // 只跑最低档，4 秒样片几秒内完成
        p.setProfiles(List.of("360p"));
        p.setTimeout(Duration.ofMinutes(3));
        p.setWorkDir(Path.of(System.getProperty("java.io.tmpdir"), "yichen-drama-it").toString());
        return p;
    }

    private static StorageProperties storageProps() {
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