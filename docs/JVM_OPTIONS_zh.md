# 自定义 JVM 参数

[English](JVM_OPTIONS.md)

EasyPostman 的原生安装包（macOS DMG、Windows 安装版/绿色版、Linux DEB/RPM）由 jpackage 生成，JVM 参数写在安装目录的 `EasyPostman.cfg` 中。应用目前没有提供界面修改入口，如需调整内存或 GC，可以直接编辑该文件。

> ⚠️ 修改前请先备份 `EasyPostman.cfg`。参数写错会导致应用无法启动，还原备份即可恢复。
>
> ⚠️ 升级或重新安装会覆盖该文件，升级后需要重新修改。

## 配置文件位置

| 平台 | 文件路径 | 说明 |
|---|---|---|
| macOS | `/Applications/EasyPostman.app/Contents/app/EasyPostman.cfg` | 在访达中右键 `EasyPostman.app` →「显示包内容」，或用终端编辑 |
| Windows 安装版 | `C:\Program Files\EasyPostman\app\EasyPostman.cfg` | 需要以管理员身份运行记事本等编辑器 |
| Windows 绿色版 | `<解压目录>\app\EasyPostman.cfg` | 直接编辑 |
| Linux DEB / RPM | `/opt/easypostman/lib/app/EasyPostman.cfg` | 需要 `sudo` |

同目录下的 `EasyPostmanMCP.cfg` 属于 MCP 启动器，只影响 MCP Server 进程，与桌面应用互不影响。

## 文件格式

`[JavaOptions]` 段中每行一个参数，格式为 `java-options=<参数>`，例如：

```ini
[JavaOptions]
java-options=-Xms256m
java-options=-Xmx1g
java-options=-XX:+UseG1GC
...
```

注意：

- 只修改需要调整的行，不要删除 `--add-opens`、`--add-exports`、`-Dfile.encoding` 等其他参数。
- 不要在行尾追加 `#` 注释。
- 同一参数不要重复出现；修改时直接替换原有的行。

## 常见示例

### 降低内存占用

将最大堆调小，并改用占用更低的 SerialGC：

1. 将 `-Xms256m` 改为 `-Xms64m`（初始堆必须小于等于最大堆，否则无法启动）。
2. 将 `-Xmx1g` 改为 `-Xmx256m`。
3. 将 `-XX:+UseG1GC` **替换**为 `-XX:+UseSerialGC`。不能同时保留两种 GC，否则 JVM 会报错退出。
4. 删除以下 G1 专用参数所在的行：
   - `-XX:MaxGCPauseMillis=200`
   - `-XX:InitiatingHeapOccupancyPercent=45`
   - `-XX:+UseStringDeduplication`

修改后的相关行：

```ini
java-options=-Xms64m
java-options=-Xmx256m
java-options=-XX:+UseSerialGC
```

最大堆过小时，大响应体、压测或大型集合可能触发内存不足（OutOfMemoryError），请根据实际使用情况调整。

### 处理大响应或高并发压测

只需调大最大堆，例如：

```ini
java-options=-Xmx2g
```

## 生效与验证

1. 完全退出 EasyPostman（macOS 使用 `⌘Q`，确认程序坞中已无运行标记）。
2. 重新启动应用。
3. 查看状态栏右下角的内存显示（`已用 / 最大`），最大值应接近新设置的 `-Xmx`。

## macOS 提示「已损坏」或无法打开

修改 `.app` 内的文件可能使 macOS 认为应用签名失效。如遇到此情况，在终端执行：

```bash
xattr -cr /Applications/EasyPostman.app
```

仍无法打开时，重新进行本地签名：

```bash
codesign --force --deep -s - /Applications/EasyPostman.app
```

## 跨平台 JAR

使用 `easy-postman-{version}.jar` 时，直接在命令行传入参数即可：

```bash
java -Xms64m -Xmx256m -XX:+UseSerialGC -jar easy-postman-{version}.jar
```
