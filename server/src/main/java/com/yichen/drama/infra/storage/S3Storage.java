package com.yichen.drama.infra.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** S3 协议实现：RustFS 本地、OSS/COS 线上共用，差异只在配置。 */
public class S3Storage implements ObjectStorage {

    private static final Logger log = LoggerFactory.getLogger(S3Storage.class);
    private static final Duration MAX_TTL = Duration.ofDays(7);

    private final S3Client s3Client;
    private final S3Presigner presigner;
    private final StorageProperties props;

    public S3Storage(S3Client s3Client, S3Presigner presigner, StorageProperties props) {
        this.s3Client = s3Client;
        this.presigner = presigner;
        this.props = props;
    }

    @Override
    public String presignPut(String key, String contentType, Duration ttl) {
        checkTtl(ttl);
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(props.getBucket())
                    .key(key)
                    .contentType(contentType)
                    .build();
            return presigner.presignPutObject(PutObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .putObjectRequest(request)
                            .build())
                    .url().toString();
        } catch (RuntimeException e) {
            throw new StorageException("presign put failed, key=" + key, e);
        }
    }

    @Override
    public String presignGet(String key, Duration ttl) {
        checkTtl(ttl);
        try {
            return presigner.presignGetObject(GetObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .getObjectRequest(b -> b.bucket(props.getBucket()).key(key))
                            .build())
                    .url().toString();
        } catch (RuntimeException e) {
            throw new StorageException("presign get failed, key=" + key, e);
        }
    }

    @Override
    public boolean exists(String key) {
        try {
            s3Client.headObject(headRequest(key));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw new StorageException("head object failed, key=" + key, e);
        }
    }

    @Override
    public long size(String key) {
        try {
            return s3Client.headObject(headRequest(key)).contentLength();
        } catch (S3Exception e) {
            throw new StorageException("head object failed, key=" + key, e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(props.getBucket())
                    .key(key)
                    .build());
        } catch (S3Exception e) {
            log.warn("delete object failed, key={}", key, e);
            throw new StorageException("delete object failed, key=" + key, e);
        }
    }

    @Override
    public int deletePrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            throw new IllegalArgumentException("prefix must not be blank");
        }
        int deleted = 0;
        try {
            ListObjectsV2Iterable pages = s3Client.listObjectsV2Paginator(
                    ListObjectsV2Request.builder().bucket(props.getBucket()).prefix(prefix).build());
            for (ListObjectsV2Response page : pages) {
                for (S3Object object : page.contents()) {
                    s3Client.deleteObject(DeleteObjectRequest.builder()
                            .bucket(props.getBucket())
                            .key(object.key())
                            .build());
                    deleted++;
                }
            }
        } catch (S3Exception e) {
            log.warn("delete prefix failed, prefix={}, deleted={}", prefix, deleted, e);
            throw new StorageException("delete prefix failed, prefix=" + prefix, e);
        }
        return deleted;
    }

    private HeadObjectRequest headRequest(String key) {
        return HeadObjectRequest.builder().bucket(props.getBucket()).key(key).build();
    }

    @Override
    public void put(String key, Path file, String contentType) {
        try {
            s3Client.putObject(PutObjectRequest.builder()
                            .bucket(props.getBucket())
                            .key(key)
                            .contentType(contentType)
                            .build(),
                    RequestBody.fromFile(file));
        } catch (RuntimeException e) {
            throw new StorageException("put object failed, key=" + key, e);
        }
    }

    @Override
    public InputStream getStream(String key) {
        try {
            return s3Client.getObject(GetObjectRequest.builder()
                    .bucket(props.getBucket())
                    .key(key)
                    .build());
        } catch (RuntimeException e) {
            throw new StorageException("open stream failed, key=" + key, e);
        }
    }

    @Override
    public InputStream getStream(String key, long offset, long length) {
        if (offset < 0 || length <= 0) {
            throw new StorageException("invalid range, key=" + key + ", offset=" + offset + ", length=" + length);
        }
        try {
            return s3Client.getObject(GetObjectRequest.builder()
                    .bucket(props.getBucket())
                    .key(key)
                    .range("bytes=" + offset + "-" + (offset + length - 1))
                    .build());
        } catch (RuntimeException e) {
            throw new StorageException("open range stream failed, key=" + key, e);
        }
    }

    @Override
    public void download(String key, Path target) {
        try {
            Files.createDirectories(target.getParent());
            // SDK 的 toFile 遇到已存在文件会直接失败；残留同名文件（上次崩溃）先清掉
            Files.deleteIfExists(target);
            s3Client.getObject(GetObjectRequest.builder()
                            .bucket(props.getBucket())
                            .key(key)
                            .build(),
                    ResponseTransformer.toFile(target));
        } catch (IOException e) {
            throw new StorageException("prepare target failed, key=" + key, e);
        } catch (RuntimeException e) {
            throw new StorageException("download object failed, key=" + key, e);
        }
    }

    private void checkTtl(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.compareTo(MAX_TTL) > 0) {
            throw new IllegalArgumentException("ttl must be within (0, 7d], got " + ttl);
        }
    }
}