package com.laker.postman.platform.update.asset;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

public class AssetFinderTest {

    private static final String SHA256 = "594c1df272238a0b470ad0c7a74aa7151c65e2a957435dfefc135039f45cca75";

    private final AssetFinder finder = new AssetFinder();

    @Test
    public void shouldReturnSha256OfTheAssetWithTheSameFileName() {
        JSONArray assets = new JSONArray()
                .set(asset("EasyPostman-6.3.10-macos-arm64.dmg", "sha256:" + "a".repeat(64)))
                .set(asset("EasyPostman-6.3.10-windows-x64.exe", "sha256:" + SHA256.toUpperCase()));

        assertEquals(finder.findSha256(assets,
                "https://github.com/lakernote/easy-postman/releases/download/v6.3.10/EasyPostman-6.3.10-windows-x64.exe"),
                SHA256);
    }

    @Test
    public void shouldMatchAFallbackUrlByFileName() {
        JSONArray assets = new JSONArray().set(asset("EasyPostman-6.3.10-windows-x64.exe", "sha256:" + SHA256));

        assertEquals(finder.findSha256(assets,
                "https://gitee.com/lakernote/easy-postman/releases/download/v6.3.10/EasyPostman-6.3.10-windows-x64.exe"),
                SHA256);
    }

    @Test
    public void shouldReturnNullWhenTheAssetHasNoUsableDigest() {
        JSONArray assets = new JSONArray()
                .set(asset("no-digest.exe", null))
                .set(asset("md5.exe", "md5:" + "a".repeat(32)))
                .set(asset("short.exe", "sha256:abc"));

        assertNull(finder.findSha256(assets, "https://example.com/no-digest.exe"));
        assertNull(finder.findSha256(assets, "https://example.com/md5.exe"));
        assertNull(finder.findSha256(assets, "https://example.com/short.exe"));
        assertNull(finder.findSha256(assets, "https://example.com/missing.exe"));
        assertNull(finder.findSha256(null, "https://example.com/no-digest.exe"));
    }

    private static JSONObject asset(String name, String digest) {
        JSONObject asset = new JSONObject()
                .set("name", name)
                .set("browser_download_url", "https://github.com/lakernote/easy-postman/releases/download/v6.3.10/" + name);
        if (digest != null) {
            asset.set("digest", digest);
        }
        return asset;
    }
}
