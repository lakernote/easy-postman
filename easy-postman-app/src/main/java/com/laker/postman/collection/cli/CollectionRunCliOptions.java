package com.laker.postman.collection.cli;

import com.laker.postman.workspace.cli.ResponseBodyMode;
import com.laker.postman.workspace.cli.WorkspaceRunOptions;
import lombok.Builder;
import lombok.Value;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Value
public class CollectionRunCliOptions {
    boolean help;
    String workspace;
    List<String> collections;
    String environment;
    Path iterationDataPath;
    Integer iterationCount;
    List<String> folders;
    Path workingDirectory;
    Path outPath;
    boolean bail;
    ResponseBodyMode responseBodyMode;
    int responseBodyLimit;

    @Builder
    public CollectionRunCliOptions(Boolean help,
                                   String workspace,
                                   List<String> collections,
                                   String environment,
                                   Path iterationDataPath,
                                   Integer iterationCount,
                                   List<String> folders,
                                   Path workingDirectory,
                                   Path outPath,
                                   Boolean bail,
                                   ResponseBodyMode responseBodyMode,
                                   Integer responseBodyLimit) {
        this.help = help != null && help;
        this.workspace = workspace;
        this.collections = collections == null ? List.of() : List.copyOf(collections);
        this.environment = environment;
        this.iterationDataPath = iterationDataPath;
        this.iterationCount = iterationCount;
        this.folders = folders == null ? List.of() : List.copyOf(folders);
        this.workingDirectory = workingDirectory;
        this.outPath = outPath;
        this.bail = bail != null && bail;
        this.responseBodyMode = responseBodyMode == null ? ResponseBodyMode.FAILED : responseBodyMode;
        this.responseBodyLimit = responseBodyLimit == null
                ? ResponseBodyMode.DEFAULT_PREVIEW_CHARS
                : responseBodyLimit;
    }

    public static CollectionRunCliOptions parse(String[] args) {
        String[] safeArgs = args == null ? new String[0] : args;
        boolean help = false;
        String workspace = null;
        List<String> collections = new ArrayList<>();
        String environment = null;
        Path iterationDataPath = null;
        Integer iterationCount = null;
        List<String> folders = new ArrayList<>();
        Path workingDirectory = null;
        Path outPath = null;
        boolean bail = false;
        ResponseBodyMode responseBodyMode = ResponseBodyMode.FAILED;
        Integer responseBodyLimit = null;

        int index = 2;
        if (index < safeArgs.length && !safeArgs[index].startsWith("-")) {
            workspace = safeArgs[index++];
        }
        while (index < safeArgs.length) {
            String arg = safeArgs[index++];
            switch (arg) {
                case "--help", "-h" -> help = true;
                case "--workspace", "-w" -> {
                    if (workspace != null) {
                        throw new IllegalArgumentException("Workspace may be specified only once");
                    }
                    workspace = requiredValue(safeArgs, index++, arg);
                }
                case "--collection", "-c" -> collections.add(requiredValue(safeArgs, index++, arg));
                case "--environment", "-e" -> environment = requiredValue(safeArgs, index++, arg);
                case "--iteration-data", "-d" -> iterationDataPath = Path.of(requiredValue(safeArgs, index++, arg));
                case "--iteration-count", "-n" -> iterationCount = parsePositiveInt(
                        requiredValue(safeArgs, index++, arg),
                        arg
                );
                case "--folder" -> folders.add(requiredValue(safeArgs, index++, arg));
                case "--working-dir" -> workingDirectory = Path.of(requiredValue(safeArgs, index++, arg));
                case "--out" -> outPath = Path.of(requiredValue(safeArgs, index++, arg));
                case "--bail" -> bail = true;
                case ResponseBodyMode.OPTION -> responseBodyMode = ResponseBodyMode.parse(
                        requiredValue(safeArgs, index++, arg)
                );
                case ResponseBodyMode.LIMIT_OPTION -> responseBodyLimit = ResponseBodyMode.parseLimit(
                        requiredValue(safeArgs, index++, arg)
                );
                default -> throw new IllegalArgumentException("Unknown option: " + arg);
            }
        }
        if (!help && (workspace == null || workspace.isBlank())) {
            throw new IllegalArgumentException("Workspace directory is required");
        }

        return CollectionRunCliOptions.builder()
                .help(help)
                .workspace(workspace)
                .collections(collections)
                .environment(environment)
                .iterationDataPath(iterationDataPath)
                .iterationCount(iterationCount)
                .folders(folders)
                .workingDirectory(workingDirectory)
                .outPath(outPath)
                .bail(bail)
                .responseBodyMode(responseBodyMode)
                .responseBodyLimit(responseBodyLimit)
                .build();
    }

    private static String requiredValue(String[] args, int index, String optionName) {
        if (index >= args.length
                || args[index] == null
                || args[index].isBlank()
                || isKnownOption(args[index])) {
            throw new IllegalArgumentException(optionName + " requires a value");
        }
        return args[index];
    }

    private static boolean isKnownOption(String value) {
        return switch (value) {
            case "--help", "-h",
                 "--workspace", "-w",
                 "--collection", "-c",
                 "--environment", "-e",
                 "--iteration-data", "-d",
                 "--iteration-count", "-n",
                 "--folder", "--working-dir", "--out", "--bail",
                 ResponseBodyMode.OPTION, ResponseBodyMode.LIMIT_OPTION -> true;
            default -> false;
        };
    }

    private static int parsePositiveInt(String value, String optionName) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new IllegalArgumentException(optionName + " must be positive");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(optionName + " must be a number");
        }
    }

    WorkspaceRunOptions toRunOptions() {
        return WorkspaceRunOptions.builder()
                .workspace(workspace)
                .environment(environment)
                .iterationDataPath(iterationDataPath)
                .iterationCount(iterationCount)
                .workingDirectory(workingDirectory)
                .bail(bail)
                .build();
    }
}
