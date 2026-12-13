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

package com.nageoffer.ai.ragent.agent.controller;

import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.ragent.agent.config.ConditionalOnAgentEngine;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 项目空间目录浏览
 * <p>
 * 浏览器碰不到本地磁盘，所以「选择项目空间」这一步必须由后端代劳：这里只返回目录，
 * 不返回文件内容，也不提供任何写操作。
 * <p>
 * 可浏览范围由 {@code agent.workspace.roots} 划定，必须与 mcp-server 的
 * {@code mcp.file.allowed-roots} 保持一致，否则会出现「能选中但工具调不动」的割裂。
 * <p>
 * 未显式配置时自动放开到「用户家目录 + 本机所有盘符」，所以可以选 D:/E: 上的项目；
 * 系统目录与依赖产物目录单独用黑名单挡掉，避免模型在 C:/Windows 里乱翻。
 */
@RestController
@ConditionalOnAgentEngine
public class AgentWorkspaceController {

    /**
     * 系统目录黑名单：即使白名单开到了整个盘符，也不许进
     * <p>
     * 只放真正的系统区与用户配置区，不要塞 templates / dist 这类常见项目目录名，
     * 否则会把正常项目误判成越界
     */
    private static final Set<String> DENY_DIRS = Set.of(
            "windows", "windows.old", "$windows.~bt", "$windows.~ws", "program files", "program files (x86)",
            "programdata", "recovery", "$recycle.bin", "system volume information", "$winreagent",
            "config.msi", "msocache", "perflogs", "boot", "efi", "system.sav",
            "appdata", "application data", "local settings", "cookies", "documents and settings", "all users",
            "intel", "amd", "nvidia");

    /**
     * 只用于列表展示的降噪目录：依赖、构建产物、Shell 快捷方式目录
     * <p>
     * 仅在浏览时跳过，不做越界判定——项目里真的存在同名的 build/dist 仍然可以被选中与读写
     */
    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", ".svn", ".idea", ".vscode", "node_modules", "target", "build", "dist",
            "__pycache__", ".gradle", ".m2", "venv", ".venv", ".next", "coverage",
            "nethood", "printhood", "recent", "sendto", "templates", "start menu", "my documents");

    private final List<Path> roots;

    /**
     * @param roots 逗号分隔的白名单根目录；留空表示自动放开到用户家目录与所有盘符
     */
    public AgentWorkspaceController(@Value("${agent.workspace.roots:}") String roots) {
        Set<Path> resolved = new LinkedHashSet<>();
        if (StrUtil.isNotBlank(roots)) {
            Arrays.stream(roots.split(","))
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .map(path -> Paths.get(path).toAbsolutePath().normalize())
                    .forEach(resolved::add);
        } else {
            resolved.add(homeDir());
            resolved.addAll(driveRoots());
        }
        this.roots = List.copyOf(resolved);
    }

    @GetMapping("/agent/v1/workspace/roots")
    public Result<List<Map<String, String>>> roots() {
        List<Map<String, String>> list = new ArrayList<>();
        for (Path root : roots) {
            Map<String, String> item = new LinkedHashMap<>();
            String name = root.getFileName() == null ? root.toString() : root.getFileName().toString();
            item.put("name", name);
            item.put("path", root.toString());
            item.put("kind", root.equals(homeDir()) ? "home" : "root");
            list.add(item);
        }
        return Results.success(list);
    }

    /**
     * 列出某个目录下的子目录，{@code path} 为空时落到第一个根目录
     */
    @GetMapping("/agent/v1/workspace/browse")
    public Result<Map<String, Object>> browse(@RequestParam(required = false) String path) {
        Path dir;
        if (StrUtil.isBlank(path)) {
            dir = roots.isEmpty() ? homeDir() : roots.get(0);
        } else {
            dir = Paths.get(path.trim()).toAbsolutePath().normalize();
        }
        if (!inScope(dir)) {
            throw new IllegalArgumentException("该路径不在可浏览范围内");
        }
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("目录不存在: " + dir);
        }

        List<Map<String, String>> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                String name = child.getFileName().toString();
                if (name.startsWith(".") || isDenied(child) || isSkipped(name)) {
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("path", child.toString());
                entries.add(item);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("读取目录失败: " + dir.getFileName());
        }
        entries.sort(Comparator.comparing(item -> item.get("name").toLowerCase(Locale.ROOT)));

        Path parent = dir.getParent();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("path", dir.toString());
        result.put("parent", parent != null && inScope(parent) ? parent.toString() : null);
        result.put("entries", entries);
        return Results.success(result);
    }

    private boolean inScope(Path path) {
        if (isDenied(path)) {
            return false;
        }
        boolean windows = isWindows();
        for (Path root : roots) {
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
     * 路径里任何一段落在系统黑名单内即视为越界
     */
    private boolean isDenied(Path path) {
        for (Path segment : path) {
            String name = segment.toString().toLowerCase(Locale.ROOT);
            if (DENY_DIRS.contains(name) || name.startsWith("$windows.")) {
                return true;
            }
        }
        return false;
    }

    private boolean isSkipped(String name) {
        return SKIP_DIRS.contains(name.toLowerCase(Locale.ROOT));
    }

    private static Path homeDir() {
        return Paths.get(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private static List<Path> driveRoots() {
        List<Path> list = new ArrayList<>();
        for (Path root : FileSystems.getDefault().getRootDirectories()) {
            Path normalized = root.toAbsolutePath().normalize();
            if (Files.isDirectory(normalized)) {
                list.add(normalized);
            }
        }
        return list;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
