# Custom JVM Options

[中文](JVM_OPTIONS_zh.md)

EasyPostman native packages (macOS DMG, Windows installer/portable, Linux DEB/RPM) are built with jpackage, and their JVM options are stored in `EasyPostman.cfg` inside the installation directory. The app does not provide a UI for these options yet. To change memory or GC settings, edit that file directly.

> ⚠️ Back up `EasyPostman.cfg` before editing. An invalid option prevents the app from starting; restoring the backup fixes it.
>
> ⚠️ Upgrading or reinstalling overwrites this file, so reapply your changes after each upgrade.

## File location

| Platform | Path | Notes |
|---|---|---|
| macOS | `/Applications/EasyPostman.app/Contents/app/EasyPostman.cfg` | In Finder, right-click `EasyPostman.app` → "Show Package Contents", or edit it from Terminal |
| Windows installer | `C:\Program Files\EasyPostman\app\EasyPostman.cfg` | Run Notepad or your editor as administrator |
| Windows portable | `<extracted folder>\app\EasyPostman.cfg` | Edit directly |
| Linux DEB / RPM | `/opt/easypostman/lib/app/EasyPostman.cfg` | Requires `sudo` |

The `EasyPostmanMCP.cfg` file in the same directory belongs to the MCP launcher. It only affects the MCP Server process, not the desktop app.

## File format

Each option is one line in the `[JavaOptions]` section, written as `java-options=<option>`:

```ini
[JavaOptions]
java-options=-Xms256m
java-options=-Xmx1g
java-options=-XX:+UseG1GC
...
```

Notes:

- Change only the lines you need. Do not remove `--add-opens`, `--add-exports`, `-Dfile.encoding`, or other options.
- Do not append `#` comments to the end of a line.
- Do not repeat an option; replace the existing line instead.

## Examples

### Reduce memory usage

Lower the maximum heap and switch to the lighter SerialGC:

1. Change `-Xms256m` to `-Xms64m`. The initial heap must not exceed the maximum heap, or the JVM will not start.
2. Change `-Xmx1g` to `-Xmx256m`.
3. **Replace** `-XX:+UseG1GC` with `-XX:+UseSerialGC`. Two collectors cannot be enabled at the same time; the JVM exits with an error.
4. Delete the lines containing these G1-specific options:
   - `-XX:MaxGCPauseMillis=200`
   - `-XX:InitiatingHeapOccupancyPercent=45`
   - `-XX:+UseStringDeduplication`

The resulting lines:

```ini
java-options=-Xms64m
java-options=-Xmx256m
java-options=-XX:+UseSerialGC
```

With a very small heap, large responses, load tests, or large collections may cause an OutOfMemoryError. Adjust the values to your workload.

### Large responses or heavy load tests

Only raise the maximum heap, for example:

```ini
java-options=-Xmx2g
```

## Apply and verify

1. Quit EasyPostman completely (on macOS, use `⌘Q` and make sure the Dock no longer shows it as running).
2. Start the app again.
3. Check the memory indicator in the bottom-right status bar (`used / max`). The max value should be close to the new `-Xmx`.

## macOS reports the app is damaged or cannot be opened

Editing files inside the `.app` bundle may make macOS treat the signature as invalid. If that happens, run:

```bash
xattr -cr /Applications/EasyPostman.app
```

If it still cannot be opened, re-sign it locally:

```bash
codesign --force --deep -s - /Applications/EasyPostman.app
```

## Cross-platform JAR

When using `easy-postman-{version}.jar`, pass options on the command line:

```bash
java -Xms64m -Xmx256m -XX:+UseSerialGC -jar easy-postman-{version}.jar
```
