package com.yichen.drama.infra.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 只验证签名结果的形状与约束，不访问任何真实存储。 */
class S3StorageTest {

    private S3Storage storage;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties();
        props.setEndpoint("http://127.0.0.1:19000");
        props.setRegion("us-east-1");
        props.setAccessKey("test-key");
        props.setSecretKey("test-secret");
        props.setBucket("yichen-drama-media");

        StaticCredentialsProvider credentials = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey()));
        S3Configuration s3Config = S3Configuration.builder().pathStyleAccessEnabled(true).build();

        S3Client client = S3Client.builder()
                .endpointOverride(URI.create(props.getEndpoint()))
                .region(Region.of(props.getRegion()))
                .credentialsProvider(credentials)
                .serviceConfiguration(s3Config)
                .build();
        S3Presigner presigner = S3Presigner.builder()
                .endpointOverride(URI.create(props.getEndpoint()))
                .region(Region.of(props.getRegion()))
                .credentialsProvider(credentials)
                .serviceConfiguration(s3Config)
                .build();

        storage = new S3Storage(client, presigner, props);
    }

    @Test
    @DisplayName("上传地址：带签名、有效期、桶与 key 均正确")
    void presignPut_shouldCarrySignatureAndTtl() {
        String url = storage.presignPut("drama/1/ep1/src/abc.mp4", "video/mp4", Duration.ofMinutes(15));

        assertThat(url)
                .startsWith("http://127.0.0.1:19000/yichen-drama-media/")
                .contains("drama/1/ep1/src/abc.mp4")
                .contains("X-Amz-Signature=")
                .contains("X-Amz-Expires=900");
    }

    @Test
    @DisplayName("下载地址：同样带签名与有效期")
    void presignGet_shouldCarrySignatureAndTtl() {
        String url = storage.presignGet("drama/1/ep1/hls/720p/index.m3u8", Duration.ofMinutes(15));

        assertThat(url)
                .contains("drama/1/ep1/hls/720p/index.m3u8")
                .contains("X-Amz-Signature=")
                .contains("X-Amz-Expires=900");
    }

    @Test
    @DisplayName("有效期超过 7 天直接拒绝，SigV4 上限如此")
    void presign_shouldRejectTtlOverSevenDays() {
        assertThatThrownBy(() -> storage.presignPut("k", "video/mp4", Duration.ofDays(8)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ttl");
    }

    @Test
    @DisplayName("负有效期同样拒绝")
    void presign_shouldRejectNegativeTtl() {
        assertThatThrownBy(() -> storage.presignGet("k", Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}