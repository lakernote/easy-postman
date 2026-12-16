package com.laker.postman.platform.update.asset;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import lombok.extern.slf4j.Slf4j;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 资源查找器 - 从发布信息中提取合适的下载链接
 */
@Slf4j
public class AssetFinder {

    private static final String BROWSER_DOWNLOAD_URL = "browser_download_url";
    private static final String DIGEST = "digest";
    private static final String SHA256_PREFIX = "sha256:";
    private static final Pattern SHA256_HEX = Pattern.compile("[0-9a-f]{64}");


    /**
     * 根据扩展名查找资源
     *
     * @param assets    资源列表
     * @param extension 文件扩展名（如 ".dmg", ".exe"）
     * @return 下载 URL，未找到返回 null
     */
    public String findByExtension(JSONArray assets, String extension) {
        for (int i = 0; i < assets.size(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.getStr("name");
            if (name != null && name.endsWith(extension)) {
                String url = asset.getStr(BROWSER_DOWNLOAD_URL);
                log.debug("Found asset: {} -> {}", name, url);
                return url;
            }
        }
        return null;
    }

    /**
     * 根据模式查找资源
     *
     * @param assets  资源列表
     * @param pattern 匹配模式（如 "-portable.zip"）
     * @return 下载 URL，未找到返回 null
     */
    public String findByPattern(JSONArray assets, String pattern) {
        for (int i = 0; i < assets.size(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.getStr("name");
            if (name != null && name.contains(pattern)) {
                String url = asset.getStr(BROWSER_DOWNLOAD_URL);
                log.debug("Found asset by pattern '{}': {} -> {}", pattern, name, url);
                return url;
            }
        }
        return null;
    }

    /**
     * 按多个模式依次查找资源，返回首个命中的下载 URL
     */
    public String findFirstByPatterns(JSONArray assets, String... patterns) {
        if (patterns == null) {
            return null;
        }
        for (String pattern : patterns) {
            if (pattern == null || pattern.isBlank()) {
                continue;
            }
            String url = findByPattern(assets, pattern);
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    /**
     * Returns the SHA-256 that the release API publishes in the {@code digest} field of the asset with the same
     * file name as {@code downloadUrl}, so a mirror URL resolves to the digest of the original asset.
     *
     * @return lowercase hex digest, or {@code null} when the asset is missing or has no SHA-256 digest
     */
    public String findSha256(JSONArray assets, String downloadUrl) {
        if (assets == null || downloadUrl == null) {
            return null;
        }
        String fileName = fileNameOf(downloadUrl);
        for (int i = 0; i < assets.size(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String url = asset.getStr(BROWSER_DOWNLOAD_URL);
            if (url == null || !fileName.equals(fileNameOf(url))) {
                continue;
            }
            String digest = asset.getStr(DIGEST);
            if (digest != null && digest.startsWith(SHA256_PREFIX)) {
                String hex = digest.substring(SHA256_PREFIX.length()).toLowerCase(Locale.ROOT);
                if (SHA256_HEX.matcher(hex).matches()) {
                    return hex;
                }
            }
            return null;
        }
        return null;
    }

    private static String fileNameOf(String url) {
        int query = url.indexOf('?');
        String path = query < 0 ? url : url.substring(0, query);
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
