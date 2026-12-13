/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nageoffer.ai.ragent.mcp.executor.common;

import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.ragent.mcp.config.McpToolAnnotations;
import com.nageoffer.ai.ragent.mcp.executor.McpToolResults;
import com.nageoffer.ai.ragent.mcp.executor.McpToolSchema;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.JsonSchema;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.nageoffer.ai.ragent.mcp.executor.McpToolSchema.integer;
import static com.nageoffer.ai.ragent.mcp.executor.McpToolSchema.string;

/**
 * 本地文件工具：列目录、读文本、按关键词搜文件，外加一个需要确认才执行的写文件
 * <p>
 * 前三个是只读的，走 {@code READ_ONLY}；{@code write_file} 声明 {@code WRITE}，
 * 并在意图树里勾上 {@code require_confirm}，调用前会先弹确认卡，用户点确认才真正落盘。
 * <p>
 * 所有路径都要落到 {@code mcp.file.allowed-roots} 声明的根目录之内，否则一律回绝：
 * 模型会照着用户随口说的一句话拼绝对路径，没有这层围栏，一句「帮我看看 C 盘」就能把整台机器读穿。
 */
@Slf4j
@Component
public class FileSystemMcpExecutor {

    private static final String TOOL_LIST_DIR = "list_dir";

    private static final String TOOL_READ_FILE = "read_file";

    private static final String TOOL_SEARCH_FILES = "search_files";

    private static final String TOOL_WRITE_FILE = "write_file";

    private static final List<String> WRITE_MODES = List.of("create", "overwrite");

    /**
     * 用户在页面上选中的项目空间，由 Agent 侧通过 _meta 透传
     * <p>
     * 键名与 {@code AgentMcpMeta.WORKSPACE_KEY} 保持一致；服务端独立启动，不依赖 agent 模块
     */
    private static final String META_WORKSPACE = "com.nageoffer.ragent/workspace";

    /**
     * 四个文件工具共用的一句路径说明：模型看不到用户在页面上选的空间，只能靠相对路径落到那里
     */
    private static final String WORKSPACE_HINT =
            "path 可以给相对路径（相对用户选中的项目空间），也可以只给文件名；"
                    + "给「.」表示项目空间根目录，返回结果里会带上解析后的绝对路径";

    /**
     * 二进制与归档类扩展名，直接跳过：按 UTF-8 读出来是乱码，塞给模型只会污染上下文
     */
    private static final Set<String> BINARY_EXTENSIONS = Set.of(
            "exe", "dll", "so", "dylib", "class", "jar", "war", "zip", "7z", "rar", "gz", "tar", "xz",
            "png", "jpg", "jpeg", "gif", "bmp", "webp", "ico", "svg", "mp3", "mp4", "avi", "mov", "mkv",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "db", "sqlite", "bin", "dat", "lock");

    /**
     * 依赖与构建产物目录，遍历时整体跳过：node_modules 一个目录就能把搜索结果全占满
     */
    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", ".svn", ".idea", ".vscode", "node_modules", "target", "build", "dist",
            "__pycache__", ".gradle", ".m2", "venv", ".venv", ".next", "coverage");

    /**
     * 系统目录黑名单：即使白名单开到了整个盘符，也不许在这里读写
     * <p>
     * 与 agent 侧 {@code AgentWorkspaceController} 的黑名单保持一致，否则浏览时看得见、
     * 真去调工具又被回绝，体验会割裂
     */
    private static final Set<String> BLOCKED_DIRS = Set.of(
            "windows", "windows.old", "$windows.~bt", "$windows.~ws", "program files", "program files (x86)",
            "programdata", "recovery", "$recycle.bin", "system volume information", "$winreagent",
            "config.msi", "msocache", "perflogs", "boot", "efi", "system.sav",
            "appdata", "application data", "local settings", "cookies", "documents and settings", "all users",
            "intel", "amd", "nvidia");

    private static final int MAX_DEPTH = 3;

    private static final int MAX_READ_LINES = 800;

    private final List<Path> allowedRoots;

    private final long maxReadBytes;

    private final int maxSearchResults;

    public FileSystemMcpExecutor(@Value("${mcp.file.allowed-roots:}") String allowedRoots,
                                 @Value("${mcp.file.max-read-bytes:1048576}") long maxReadBytes,
                                 @Value("${mcp.file.max-search-results:50}") int maxSearchResults) {
        Set<Path> resolved = new LinkedHashSet<>();
        if (StrUtil.isNotBlank(allowedRoots)) {
            Arrays.stream(allowedRoots.split(","))
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .map(p -> Paths.get(p).toAbsolutePath().normalize())
                    .forEach(resolved::add);
        } else {
            // 未显式配置时放开到「家目录 + 所有盘符」，系统目录另由 BLOCKED_DIRS 挡住
            resolved.add(Paths.get(System.getProperty("user.home")).toAbsolutePath().normalize());
            for (Path root : FileSystems.getDefault().getRootDirectories()) {
                Path normalized = root.toAbsolutePath().normalize();
                if (Files.isDirectory(normalized)) {
                    resolved.add(normalized);
                }
            }
        }
        this.allowedRoots = List.copyOf(resolved);
        this.maxReadBytes = maxReadBytes;
        this.maxSearchResults = maxSearchResults;
        log.info("本地文件工具已启用, 允许根目录={}, 单文件上限={}KB, 搜索命中上限={}",
                this.allowedRoots, maxReadBytes / 1024, maxSearchResults);
    }

    @Bean
    public McpServerFeatures.SyncToolSpecification listDirToolSpecification() {
        JsonSchema schema = McpToolSchema.object()
                .required(string("path", "要列出的目录绝对路径，如 D:\\idea1\\ragent"))
                .optional(integer("depth", "递归层数，1 只看当层，最大 3")
                        .defaultTo(1))
                .build();
        Tool tool = Tool.builder()
                .name(TOOL_LIST_DIR)
                .description("列出目录内容，返回子目录与文件名、大小。用来了解一个项目或文件夹的结构，"
                        + "不清楚路径时先用它确认；会自动跳过 .git、node_modules、target 等目录。"
                        + WORKSPACE_HINT)
                .inputSchema(schema)
                .annotations(McpToolAnnotations.READ_ONLY)
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> handleListDir(request))
                .build();
    }

    @Bean
    public McpServerFeatures.SyncToolSpecification readFileToolSpecification() {
        JsonSchema schema = McpToolSchema.object()
                .required(string("path", "要读取的文件绝对路径，如 D:\\idea1\\ragent\\pom.xml"))
                .optional(integer("offset", "从第几行开始读，1 表示第一行")
                        .defaultTo(1))
                .optional(integer("limit", "最多读多少行，默认 200，最大 " + MAX_READ_LINES)
                        .defaultTo(200))
                .build();
        Tool tool = Tool.builder()
                .name(TOOL_READ_FILE)
                .description("读取本地文本文件内容，返回带行号的正文。二进制文件与超过上限的大文件会被拒绝；"
                        + "文件很长时用 offset/limit 分段读，不要一次读全文。" + WORKSPACE_HINT)
                .inputSchema(schema)
                .annotations(McpToolAnnotations.READ_ONLY)
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> handleReadFile(request))
                .build();
    }

    @Bean
    public McpServerFeatures.SyncToolSpecification searchFilesToolSpecification() {
        JsonSchema schema = McpToolSchema.object()
                .required(string("query", "要搜索的关键词，按包含匹配，区分大小写"))
                .required(string("path", "搜索起始目录的绝对路径，如 D:\\idea1\\ragent\\agent"))
                .optional(string("suffix", "只搜某类文件，填扩展名如 java、yml、md；不填则不限"))
                .build();
        Tool tool = Tool.builder()
                .name(TOOL_SEARCH_FILES)
                .description("在指定目录下递归搜索文件内容，返回 文件路径:行号:该行内容。"
                        + "用来定位某个类、配置项或字符串写在哪，比逐个 read_file 快得多。" + WORKSPACE_HINT)
                .inputSchema(schema)
                .annotations(McpToolAnnotations.READ_ONLY)
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> handleSearchFiles(request))
                .build();
    }

    @Bean
    public McpServerFeatures.SyncToolSpecification writeFileToolSpecification() {
        JsonSchema schema = McpToolSchema.object()
                .required(string("path", "要写入的文件绝对路径，如 D:\\idea1\\demo\\notes.md").title("文件路径"))
                .required(string("content", "完整文件内容，换行用 \\n。覆盖已有文件必须给出全文，不接受增量片段").title("文件内容"))
                .optional(string("mode", "create 新建（文件已存在则失败）、overwrite 覆盖（会先备份原文件）")
                        .options(WRITE_MODES)
                        .defaultTo("create")
                        .title("写入方式"))
                .build();
        Tool tool = Tool.builder()
                .name(TOOL_WRITE_FILE)
                .description("在本机创建或覆盖文本文件，父目录不存在会自动创建。"
                        + "覆盖已有文件前会先留一份带时间戳的 .bak 备份。"
                        + "动手前先用 read_file 看清原内容，覆盖时把全文一起给出。" + WORKSPACE_HINT)
                .inputSchema(schema)
                .annotations(McpToolAnnotations.WRITE)
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> handleWriteFile(request))
                .build();
    }

    private CallToolResult handleListDir(CallToolRequest request) {
        long startMs = System.currentTimeMillis();
        try {
            Map<String, Object> args = McpToolResults.args(request);
            ResolveResult resolved = resolveToolPath(TOOL_LIST_DIR, MapUtil.getStr(args, "path"), request);
            if (resolved.path() == null) {
                return McpToolResults.error(resolved.error());
            }
            Path dir = resolved.path();
            if (!Files.isDirectory(dir)) {
                return McpToolResults.error("不是目录或不存在: " + dir);
            }
            Integer depth = MapUtil.getInt(args, "depth");
            int maxDepth = depth == null || depth < 1 ? 1 : Math.min(depth, MAX_DEPTH);

            String result = renderTree(dir, maxDepth);
            log.info("MCP 工具调用完成, toolId={}, path={}, depth={}, elapsed={}ms",
                    TOOL_LIST_DIR, dir, maxDepth, System.currentTimeMillis() - startMs);
            return McpToolResults.success(result);
        } catch (Exception e) {
            log.error("MCP 工具调用失败, toolId={}, elapsed={}ms",
                    TOOL_LIST_DIR, System.currentTimeMillis() - startMs, e);
            return McpToolResults.failure("列目录", e);
        }
    }

    private CallToolResult handleReadFile(CallToolRequest request) {
        long startMs = System.currentTimeMillis();
        try {
            Map<String, Object> args = McpToolResults.args(request);
            ResolveResult resolved = resolveToolPath(TOOL_READ_FILE, MapUtil.getStr(args, "path"), request);
            if (resolved.path() == null) {
                return McpToolResults.error(resolved.error());
            }
            Path file = resolved.path();
            if (!Files.isRegularFile(file)) {
                return McpToolResults.error("文件不存在: " + file);
            }
            if (isBinary(file)) {
                return McpToolResults.error("这是二进制文件，读出来是乱码，已跳过: " + file.getFileName());
            }
            long size = Files.size(file);
            if (size > maxReadBytes) {
                return McpToolResults.error(String.format(
                        "文件 %d KB，超过 %d KB 的读取上限。可以先用 search_files 定位关键词再精确读",
                        size / 1024, maxReadBytes / 1024));
            }
            Integer offset = MapUtil.getInt(args, "offset");
            Integer limit = MapUtil.getInt(args, "limit");
            int from = offset == null || offset < 1 ? 1 : offset;
            int take = limit == null || limit < 1 ? 200 : Math.min(limit, MAX_READ_LINES);

            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (lines.isEmpty()) {
                return McpToolResults.success("【文件】" + file + "\n(空文件)");
            }
            int end = Math.min(lines.size(), from - 1 + take);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("【文件】%s%n【共 %d 行】本次返回第 %d-%d 行%n%n",
                    file, lines.size(), Math.min(from, lines.size()), end));
            for (int i = from - 1; i < end; i++) {
                sb.append(String.format("%5d | %s%n", i + 1, lines.get(i)));
            }
            if (end < lines.size()) {
                sb.append(String.format("%n(还有 %d 行未读，用 offset=%d 继续)", lines.size() - end, end + 1));
            }
            log.info("MCP 工具调用完成, toolId={}, path={}, lines={}-{}, elapsed={}ms",
                    TOOL_READ_FILE, file, from, end, System.currentTimeMillis() - startMs);
            return McpToolResults.success(sb.toString().trim());
        } catch (Exception e) {
            log.error("MCP 工具调用失败, toolId={}, elapsed={}ms",
                    TOOL_READ_FILE, System.currentTimeMillis() - startMs, e);
            return McpToolResults.failure("读取文件", e);
        }
    }

    private CallToolResult handleSearchFiles(CallToolRequest request) {
        long startMs = System.currentTimeMillis();
        try {
            Map<String, Object> args = McpToolResults.args(request);
            String query = StrUtil.trimToNull(MapUtil.getStr(args, "query"));
            if (query == null) {
                return McpToolResults.error("请提供要搜索的关键词");
            }
            ResolveResult resolved = resolveToolPath(TOOL_SEARCH_FILES, MapUtil.getStr(args, "path"), request);
            if (resolved.path() == null) {
                return McpToolResults.error(resolved.error());
            }
            Path root = resolved.path();
            if (!Files.isDirectory(root)) {
                return McpToolResults.error("搜索起始目录不存在: " + root);
            }
            String suffix = StrUtil.trimToNull(MapUtil.getStr(args, "suffix"));
            if (suffix != null && suffix.contains(".")) {
                suffix = suffix.substring(suffix.lastIndexOf('.') + 1);
            }

            List<String> hits = new ArrayList<>();
            boolean truncated = false;
            try (Stream<Path> walk = Files.walk(root)) {
                List<Path> files = walk.filter(Files::isRegularFile)
                        .filter(p -> !isUnderSkippedDir(root, p))
                        .sorted(Comparator.comparing(Path::toString))
                        .toList();
                for (Path file : files) {
                    if (suffix != null && !file.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith("." + suffix.toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    if (isBinary(file)) {
                        continue;
                    }
                    try {
                        if (Files.size(file) > maxReadBytes) {
                            continue;
                        }
                        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                        for (int i = 0; i < lines.size(); i++) {
                            if (lines.get(i).contains(query)) {
                                hits.add(String.format("%s:%d: %s",
                                        root.relativize(file), i + 1, StrUtil.maxLength(lines.get(i).trim(), 200)));
                                if (hits.size() >= maxSearchResults) {
                                    truncated = true;
                                    break;
                                }
                            }
                        }
                    } catch (IOException ignored) {
                        // 单个文件读不了不影响整体搜索
                    }
                    if (truncated) {
                        break;
                    }
                }
            }

            if (hits.isEmpty()) {
                return McpToolResults.success(String.format(
                        "在 %s 下没有搜到「%s」%s", root, query, suffix == null ? "" : "（限定 ." + suffix + " 文件）"));
            }
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("【搜索】%s%n【范围】%s%n【命中】%d 处%s%n%n",
                    query, root, hits.size(), truncated ? "（已达上限，可能还有更多）" : ""));
            sb.append(String.join("\n", hits));
            log.info("MCP 工具调用完成, toolId={}, query={}, root={}, hits={}, elapsed={}ms",
                    TOOL_SEARCH_FILES, query, root, hits.size(), System.currentTimeMillis() - startMs);
            return McpToolResults.success(sb.toString().trim());
        } catch (Exception e) {
            log.error("MCP 工具调用失败, toolId={}, elapsed={}ms",
                    TOOL_SEARCH_FILES, System.currentTimeMillis() - startMs, e);
            return McpToolResults.failure("搜索文件", e);
        }
    }

    /**
     * 写文件：覆盖前先备份，create 模式遇到同名文件直接失败
     * <p>
     * 真正的确认发生在调用这里之前——意图树勾了 require_confirm，权限判定返回 ask，
     * 用户点过确认卡才会走到这个方法。所以这里只需要把「写坏了能不能退回去」兜住
     */
    private CallToolResult handleWriteFile(CallToolRequest request) {
        long startMs = System.currentTimeMillis();
        try {
            Map<String, Object> args = McpToolResults.args(request);
            ResolveResult resolved = resolveToolPath(TOOL_WRITE_FILE, MapUtil.getStr(args, "path"), request);
            if (resolved.path() == null) {
                return McpToolResults.error(resolved.error());
            }
            Path file = resolved.path();
            String content = MapUtil.getStr(args, "content");
            if (content == null) {
                return McpToolResults.error("请提供要写入的文件内容");
            }
            String mode = StrUtil.blankToDefault(MapUtil.getStr(args, "mode"), "create");
            if (Files.isDirectory(file)) {
                return McpToolResults.error("这是个目录，不能当文件写: " + file);
            }
            boolean exists = Files.exists(file);
            if (exists && "create".equals(mode)) {
                return McpToolResults.error("文件已存在: " + file
                        + "。确认要覆盖的话，把 mode 改成 overwrite 再调用一次");
            }

            String backup = null;
            if (exists) {
                String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                Path bak = file.resolveSibling(file.getFileName() + ".bak." + stamp);
                Files.copy(file, bak, StandardCopyOption.REPLACE_EXISTING);
                backup = bak.toString();
            }
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(file, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

            long size = Files.size(file);
            int lines = content.isEmpty() ? 0 : content.split("\n", -1).length;
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("【已写入】%s%n", file));
            sb.append(String.format("【大小】%d 字节  【行数】%d%n", size, lines));
            sb.append(String.format("【方式】%s%n", exists ? "覆盖（原文件已备份）" : "新建"));
            if (backup != null) {
                sb.append(String.format("【备份】%s%n", backup));
            }
            log.info("MCP 工具调用完成, toolId={}, path={}, mode={}, bytes={}, backup={}, elapsed={}ms",
                    TOOL_WRITE_FILE, file, mode, size, backup, System.currentTimeMillis() - startMs);
            return McpToolResults.success(sb.toString().trim());
        } catch (Exception e) {
            log.error("MCP 工具调用失败, toolId={}, elapsed={}ms",
                    TOOL_WRITE_FILE, System.currentTimeMillis() - startMs, e);
            return McpToolResults.failure("写文件", e);
        }
    }

    private String renderTree(Path dir, int maxDepth) throws IOException {        StringBuilder sb = new StringBuilder();
        sb.append(String.format("【目录】%s%n%n", dir));
        try (Stream<Path> walk = Files.walk(dir, maxDepth)) {
            List<Path> entries = walk.filter(p -> !p.equals(dir))
                    .filter(p -> !isUnderSkippedDir(dir, p))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
            if (entries.isEmpty()) {
                sb.append("(空目录)");
                return sb.toString();
            }
            for (Path entry : entries) {
                int depth = dir.relativize(entry).getNameCount();
                String indent = "  ".repeat(Math.max(0, depth - 1));
                String name = entry.getFileName().toString();
                if (Files.isDirectory(entry)) {
                    sb.append(String.format("%s[目录] %s/%n", indent, name));
                } else {
                    sb.append(String.format("%s%s  (%s)%n", indent, name, sizeLabel(entry)));
                }
            }
            sb.append(String.format("%n共 %d 项", entries.size()));
        }
        return sb.toString().trim();
    }

    /**
     * 解析入参路径：相对路径按当前项目空间解析，绝对路径照原样收进白名单
     * <p>
     * 空间是用户在页面上选的，模型看不到，所以它只该传相对路径或者干脆只给文件名；
     * 空间之外的一切仍然受 {@code allowed-roots} 约束，空间本身也必须落在白名单里。
     */
    private ResolveResult resolveToolPath(String toolId, String raw, CallToolRequest request) {
        Path workspace = workspace(request);
        String value = StrUtil.trimToNull(raw);
        if (value == null || ".".equals(value) || "./".equals(value)) {
            return workspace == null
                    ? new ResolveResult(null, "还没有选择项目空间。请先在页面右上角选择一个项目空间，"
                            + "或者直接给出完整路径")
                    : new ResolveResult(workspace, null);
        }
        Path candidate = Paths.get(value);
        Path path;
        if (candidate.isAbsolute()) {
            path = candidate.normalize();
        } else {
            if (workspace == null) {
                return new ResolveResult(null, "收到的是相对路径「" + value + "」，但当前没有选择项目空间。"
                        + "请选择项目空间，或给出完整路径");
            }
            path = workspace.resolve(candidate).normalize();
        }
        if (!inScope(path)) {
            log.warn("文件工具越界访问已回绝, toolId={}, path={}, roots={}", toolId, path, allowedRoots);
            return new ResolveResult(null, outOfScope());
        }
        return new ResolveResult(path, null);
    }

    /**
     * 取本次调用透传的项目空间，未选择时返回 null
     */
    private Path workspace(CallToolRequest request) {
        Map<String, Object> meta = request == null || request.meta() == null ? Map.of() : request.meta();
        Object value = meta.get(META_WORKSPACE);
        if (!(value instanceof String raw) || StrUtil.isBlank(raw)) {
            return null;
        }
        Path path = Paths.get(raw.trim()).toAbsolutePath().normalize();
        return inScope(path) ? path : null;
    }

    private record ResolveResult(Path path, String error) {
    }

    private boolean inScope(Path path) {
        if (isBlocked(path)) {
            return false;
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        for (Path root : allowedRoots) {
            if (path.startsWith(root)) {
                return true;
            }
            if (windows && path.toString().toLowerCase(Locale.ROOT)
                    .startsWith(root.toString().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 路径里任何一段落在系统目录黑名单内即视为越界
     */
    private boolean isBlocked(Path path) {
        for (Path segment : path) {
            String name = segment.toString().toLowerCase(Locale.ROOT);
            if (BLOCKED_DIRS.contains(name) || name.startsWith("$windows.")) {
                return true;
            }
        }
        return false;
    }

    private String outOfScope() {
        List<String> roots = allowedRoots.stream().map(Path::toString).toList();
        return "该路径不在允许访问的范围内。当前只能访问: " + String.join("、", roots)
                + "（系统目录除外）。需要别的目录请让管理员在 mcp.file.allowed-roots 里追加";
    }

    private boolean isUnderSkippedDir(Path root, Path file) {
        Path relative = root.relativize(file);
        for (Path part : relative) {
            if (SKIP_DIRS.contains(part.toString().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private boolean isBinary(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot > 0 && BINARY_EXTENSIONS.contains(name.substring(dot + 1));
    }

    private String sizeLabel(Path file) {
        try {
            long size = Files.size(file);
            if (size < 1024) {
                return size + " B";
            }
            if (size < 1024 * 1024) {
                return String.format("%.1f KB", size / 1024.0);
            }
            return String.format("%.1f MB", size / 1024.0 / 1024.0);
        } catch (IOException e) {
            return "大小未知";
        }
    }
}
