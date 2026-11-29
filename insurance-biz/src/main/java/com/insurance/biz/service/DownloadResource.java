package com.insurance.biz.service;

import java.io.InputStream;

/**
 * 下载所需的流和文件信息。
 * 流由 Controller 写完后关闭。
 */
public record DownloadResource(InputStream stream, String filename, String contentType) {
}
