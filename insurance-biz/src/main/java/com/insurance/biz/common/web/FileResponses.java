package com.insurance.biz.common.web;

import com.insurance.biz.service.DownloadResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/** 文件下载响应：统一处理文件名编码和 Content-Type。 */
public final class FileResponses {

    private FileResponses() {
    }

    public static ResponseEntity<InputStreamResource> attachment(DownloadResource resource) {
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (resource.contentType() != null && !resource.contentType().isBlank()) {
            try {
                mediaType = MediaType.parseMediaType(resource.contentType());
            } catch (IllegalArgumentException ignored) {
                // 类型不合法时回落到二进制流，不让下载失败
            }
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(resource.filename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(new InputStreamResource(resource.stream()));
    }
}
