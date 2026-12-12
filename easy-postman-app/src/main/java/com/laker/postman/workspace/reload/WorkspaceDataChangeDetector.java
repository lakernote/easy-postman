package com.laker.postman.workspace.reload;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.laker.postman.mock.model.MockServerDefinition;
import com.laker.postman.model.Environment;
import com.laker.postman.performance.plan.PerformancePlanStorage;
import tools.jackson.databind.JsonNode;
import com.laker.postman.service.collections.CollectionDocumentJsonCodec;
import com.laker.postman.util.JsonUtil;
import com.laker.postman.util.SafeFileUtil;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Records fingerprints of workspace data files to detect changes made by external tools.
 * <p>
 * Every check compares content digests (the data files are small and are only checked when the window gains
 * focus): comparing only size and modification time would miss external edits of the same size within the same
 * millisecond. Content equal to the last snapshot, or to the version most recently loaded/saved by the in-memory
 * data, is not treated as an external change. The digest and the structure validation use the content from the
 * same read.
 */
@Slf4j
public class WorkspaceDataChangeDetector {

    private Path dataRoot;
    /**
     * Content digest of each file at the last snapshot ({@code null} when the file did not exist). Only digests are
     * kept, not contents: collection files can be several MB, and content is only needed within a single check to
     * decide whether a changed file is loadable.
     */
    private final Map<WorkspaceDataFile, String> digests = new EnumMap<>(WorkspaceDataFile.class);

    /**
     * Rebuilds the snapshot using the current on-disk content as the baseline.
     */
    public synchronized void reset(Path dataRoot) {
        this.dataRoot = normalize(dataRoot);
        digests.clear();
        if (this.dataRoot == null) {
            return;
        }
        for (WorkspaceDataFile file : WorkspaceDataFile.values()) {
            digests.put(file, FileState.read(file.resolve(this.dataRoot)).digest());
        }
    }

    /**
     * Returns the files modified externally since the last snapshot and advances the snapshot to the current
     * on-disk state. When the data directory changes (workspace switch), only the snapshot is rebuilt; no changes
     * are reported.
     */
    public synchronized WorkspaceDataChanges detect(Path dataRoot) {
        Path normalized = normalize(dataRoot);
        if (normalized == null || !normalized.equals(this.dataRoot)) {
            reset(normalized);
            return WorkspaceDataChanges.NONE;
        }
        Set<WorkspaceDataFile> changed = EnumSet.noneOf(WorkspaceDataFile.class);
        Set<WorkspaceDataFile> unreadable = EnumSet.noneOf(WorkspaceDataFile.class);
        for (WorkspaceDataFile file : WorkspaceDataFile.values()) {
            Path path = file.resolve(normalized);
            boolean hadPrevious = digests.containsKey(file);
            String previousDigest = digests.get(file);
            FileState current = FileState.read(path);
            digests.put(file, current.digest());
            if (hadPrevious && Objects.equals(previousDigest, current.digest())) {
                continue;
            }
            // The disk content is the version most recently loaded/saved by the in-memory data (for example, our
            // own save), so no reload is needed; only the most recent version is compared. An older written value
            // restored externally is still treated as an external change.
            if (SafeFileUtil.isLoadedVersion(path, current.digest())) {
                continue;
            }
            if (!isLoadable(file, current.content())) {
                unreadable.add(file);
            } else {
                changed.add(file);
            }
        }
        return new WorkspaceDataChanges(changed, unreadable);
    }

    /**
     * A file can be reloaded only when it is missing (loaded as empty data) or its content is structurally valid
     * JSON; part-written files and files that are valid JSON but have the wrong structure are not loaded, so the
     * UI is not cleared.
     */
    public static boolean isLoadable(WorkspaceDataFile file, Path path) {
        return isLoadable(file, FileState.read(path).content());
    }

    /**
     * @param content file content; {@code null} means the file does not exist
     */
    static boolean isLoadable(WorkspaceDataFile file, String content) {
        if (content == null) {
            return true;
        }
        try {
            if (content.isBlank()) {
                return false;
            }
            JsonNode root = JsonUtil.readTree(content);
            return root != null && hasExpectedStructure(file, root, content);
        } catch (Exception e) {
            log.debug("Workspace data file {} is not loadable yet", file, e);
            return false;
        }
    }

    /**
     * Uses the same parsing logic as the real load where possible, so a file that passes validation cannot fail
     * to load and fall back to empty data.
     */
    private static boolean hasExpectedStructure(WorkspaceDataFile file, JsonNode root, String content) {
        return switch (file) {
            case COLLECTIONS -> isArrayOfObjects(root) && parsesAsCollections(content);
            case ENVIRONMENTS -> isArrayOfObjects(root) && parsesAs(content, Environment.class);
            case MOCK_SERVERS -> isArrayOfObjects(root) && parsesAs(content, MockServerDefinition.class);
            case FUNCTIONAL -> root.isObject()
                    && (!root.has("rows") || root.get("rows").isArray())
                    && (!root.has("csvState") || root.get("csvState").isObject() || root.get("csvState").isNull());
            case PERFORMANCE -> root.isObject() && new PerformancePlanStorage().loadWorkspaceFromJson(content) != null;
        };
    }

    private static boolean parsesAs(String content, Class<?> type) {
        JSONArray array = JSONUtil.parseArray(content);
        for (Object item : array) {
            JSONUtil.toBean((JSONObject) item, type);
        }
        return true;
    }

    private static boolean isArrayOfObjects(JsonNode node) {
        if (!node.isArray()) {
            return false;
        }
        for (JsonNode element : node) {
            if (!element.isObject()) {
                return false;
            }
        }
        return true;
    }

    private static boolean parsesAsCollections(String content) {
        CollectionDocumentJsonCodec.fromJson(JSONUtil.parseArray(content));
        return true;
    }

    private static Path normalize(Path path) {
        return path == null ? null : path.toAbsolutePath().normalize();
    }

    /**
     * @param digest content digest; {@code null} when the file does not exist or cannot be read
     * @param bytes  raw bytes read in the same read as the digest; {@code null} when the file does not exist
     */
    private record FileState(String digest, byte[] bytes) {

        private static final byte[] UNREADABLE = new byte[0];

        static FileState read(Path path) {
            try {
                if (!Files.isRegularFile(path)) {
                    return new FileState(null, null);
                }
                byte[] bytes = Files.readAllBytes(path);
                return new FileState(SafeFileUtil.digest(bytes), bytes);
            } catch (IOException e) {
                // The file exists but cannot be read temporarily (for example, it is locked): do not treat it
                // as "missing" and load empty data.
                return new FileState("unreadable", UNREADABLE);
            }
        }

        /**
         * Decodes the bytes read together with the digest. Only called once a file has actually changed: decoding
         * a large collection file allocates twice its size when it contains non-Latin-1 characters.
         *
         * @return file content, or {@code null} when the file does not exist
         */
        String content() {
            return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
        }
    }

    public record WorkspaceDataChanges(Set<WorkspaceDataFile> changed, Set<WorkspaceDataFile> unreadable) {

        public static final WorkspaceDataChanges NONE = new WorkspaceDataChanges(Set.of(), Set.of());

        public WorkspaceDataChanges {
            changed = Collections.unmodifiableSet(copy(changed));
            unreadable = Collections.unmodifiableSet(copy(unreadable));
        }

        public boolean isEmpty() {
            return changed.isEmpty() && unreadable.isEmpty();
        }

        private static Set<WorkspaceDataFile> copy(Set<WorkspaceDataFile> files) {
            return Optional.ofNullable(files).filter(set -> !set.isEmpty())
                    .map(EnumSet::copyOf).orElseGet(() -> EnumSet.noneOf(WorkspaceDataFile.class));
        }
    }
}
