package com.laker.postman.platform.update.asset;

/**
 * An installer download and its expected SHA-256, when available.
 */
public record UpdateAsset(String downloadUrl, String sha256) {
}
