package com.laker.postman.platform.update;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import com.laker.postman.platform.update.model.UpdateInfo;
import com.laker.postman.platform.update.source.GitHubUpdateSource;
import com.laker.postman.platform.update.source.GiteeUpdateSource;
import com.laker.postman.platform.update.source.UpdateSource;
import com.laker.postman.platform.update.source.UpdateSourceSelector;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;

public class VersionCheckerTest {

    private static final String RELEASE_TAG = "v99.0.0";
    private static final String INSTALLER_NAME = "EasyPostman-99.0.0-macos-arm64.dmg";
    private static final String INSTALLER_URL = "https://example.com/" + INSTALLER_NAME;

    private String originalOsName;
    private String originalOsArch;

    @BeforeMethod
    public void useMacArm() {
        originalOsName = System.setProperty("os.name", "Mac OS X");
        originalOsArch = System.setProperty("os.arch", "aarch64");
    }

    @AfterMethod(alwaysRun = true)
    public void restoreOs() {
        restoreProperty("os.name", originalOsName);
        restoreProperty("os.arch", originalOsArch);
    }

    @Test
    public void shouldSelectSameTagGitHubInstallerWhenGiteeIsMissingThePackage() {
        JSONObject githubRelease = release(RELEASE_TAG, "GitHub", INSTALLER_URL);
        StubSourceSelector selector = new StubSourceSelector(release(RELEASE_TAG, "Gitee", null), githubRelease);

        UpdateInfo result = new VersionChecker(selector).checkForUpdate();

        assertEquals(result.getStatus(), UpdateInfo.Status.UPDATE_AVAILABLE);
        assertSame(result.getReleaseInfo(), githubRelease);
        assertEquals(selector.requestedTag, RELEASE_TAG);
    }

    @Test
    public void shouldKeepGiteeWhenItsInstallerIsAvailable() {
        JSONObject giteeRelease = release(RELEASE_TAG, "Gitee", INSTALLER_URL);
        StubSourceSelector selector = new StubSourceSelector(giteeRelease, null);

        UpdateInfo result = new VersionChecker(selector).checkForUpdate();

        assertEquals(result.getStatus(), UpdateInfo.Status.UPDATE_AVAILABLE);
        assertSame(result.getReleaseInfo(), giteeRelease);
        assertNull(selector.requestedTag);
    }

    @Test
    public void shouldReportMissingInstallerWhenTheAlternateReleaseHasAnotherTag() {
        JSONObject giteeRelease = release(RELEASE_TAG, "Gitee", null);
        JSONObject githubRelease = release("v99.0.1", "GitHub", INSTALLER_URL);
        StubSourceSelector selector = new StubSourceSelector(giteeRelease, githubRelease);

        UpdateInfo result = new VersionChecker(selector).checkForUpdate();

        assertEquals(result.getStatus(), UpdateInfo.Status.UPDATE_AVAILABLE_NO_ASSET);
        assertSame(result.getReleaseInfo(), giteeRelease);
        assertEquals(selector.requestedTag, RELEASE_TAG);
    }

    @Test
    public void shouldReportMissingInstallerWhenTheAlternateDownloadUrlIsBlank() {
        JSONObject giteeRelease = release(RELEASE_TAG, "Gitee", null);
        JSONObject githubRelease = release(RELEASE_TAG, "GitHub", " ");
        StubSourceSelector selector = new StubSourceSelector(giteeRelease, githubRelease);

        UpdateInfo result = new VersionChecker(selector).checkForUpdate();

        assertEquals(result.getStatus(), UpdateInfo.Status.UPDATE_AVAILABLE_NO_ASSET);
        assertSame(result.getReleaseInfo(), giteeRelease);
        assertEquals(selector.requestedTag, RELEASE_TAG);
    }

    private static JSONObject release(String tag, String source, String downloadUrl) {
        JSONArray assets = new JSONArray();
        if (downloadUrl != null) {
            assets.put(new JSONObject().set("name", INSTALLER_NAME).set("browser_download_url", downloadUrl));
        }
        return new JSONObject().set("tag_name", tag).set(UpdateSource.SOURCE_METADATA_KEY, source).set("assets", assets);
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static final class StubSourceSelector extends UpdateSourceSelector {
        private final JSONObject giteeRelease;
        private final JSONObject githubRelease;
        private String requestedTag;

        private StubSourceSelector(JSONObject giteeRelease, JSONObject githubRelease) {
            super(() -> "gitee");
            this.giteeRelease = giteeRelease;
            this.githubRelease = githubRelease;
        }

        @Override
        public UpdateSource selectBestSource() {
            return new GiteeUpdateSource() {
                @Override
                public JSONObject fetchLatestReleaseInfo() {
                    return giteeRelease;
                }
            };
        }

        @Override
        public UpdateSource getFallbackSource(String primarySourceName) {
            return new GitHubUpdateSource() {
                @Override
                public JSONObject fetchReleaseByTag(String tagName) {
                    requestedTag = tagName;
                    return githubRelease;
                }
            };
        }
    }
}
