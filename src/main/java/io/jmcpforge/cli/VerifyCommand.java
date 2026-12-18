package io.jmcpforge.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.jmcpforge.verify.HttpHarness;
import io.jmcpforge.verify.Report;
import io.jmcpforge.verify.StdioHarness;
import io.jmcpforge.verify.Step;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * jmcpforge verify：对生成物执行验收——
 * mvn verify（编译+测试+打包）→ 按 .jmcpforge/metadata.json 的 transport 路由：
 * stdio 走 StdioHarness；http 拉起服务（随机端口）走 HttpHarness，可选跑官方 conformance 套件。
 */
@Command(
        name = "verify",
        description = "对生成的 MCP server 执行验收：构建 → initialize → tools/list → tools/call 断言。"
)
public class VerifyCommand implements Callable<Integer> {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CONFORMANCE_VERSION = "0.1.16"; // ✱D2 调整点：随官方套件演进升级

    @Parameters(index = "0", defaultValue = ".", description = "生成物项目目录，默认当前目录")
    private Path projectDir;

    @Option(names = "--skip-build", description = "跳过 mvn verify，直接用已有 jar 冒烟")
    private boolean skipBuild;

    @Option(names = "--conformance", description = "追加官方 @modelcontextprotocol/conformance 套件（仅 http 传输，需 Node.js）")
    private boolean conformance;

    @Option(names = "--clients", defaultValue = "", split = ",",
            description = "真实客户端冒烟：claude（需本机 claude CLI 已登录；stdio/http 通用）")
    private String[] clients;

    @Option(names = "--claude-model", defaultValue = "",
            description = "claude 冒烟透传 --model（✱G3：网关模型名与 CLI 默认不一致时指定）")
    private String claudeModel;

    @Override
    public Integer call() {
        Path dir = projectDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(dir) || !Files.exists(dir.resolve("pom.xml"))) {
            System.err.println("[错误] " + dir + " 不是生成物项目目录（缺 pom.xml）。");
            System.err.println("       提示：先在项目目录下运行，或传入项目路径参数。");
            return 1;
        }
        String transport = readTransport(dir);
        if (!checkRuntimeMatchesMetadata(dir)) {
            return 1;
        }
        if (conformance && !"http".equals(transport)) {
            System.out.println("[提示] 官方 conformance 套件只覆盖 HTTP 传输，本次（" + transport + "）将跳过该步骤。");
        }

        // 1. 构建（mvn verify：编译 + 生成物自带测试 + repackage）
        if (!skipBuild) {
            System.out.println("[1/3] mvn verify …");
            try {
                // ✱K2 实测：Windows 下 mvn 是 mvn.cmd，ProcessBuilder 无法解析（CreateProcess
                // 只自动补 .exe），须经 cmd.exe /c 走 PATHEXT；unix 直接执行
                boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
                Process mvn;
                if (windows) {
                    mvn = new ProcessBuilder("cmd.exe", "/c", "mvn", "-q", "verify")
                            .directory(dir.toFile())
                            .inheritIO()
                            .start();
                } else {
                    mvn = new ProcessBuilder("mvn", "-q", "verify")
                            .directory(dir.toFile())
                            .inheritIO()
                            .start();
                }
                if (!mvn.waitFor(5, TimeUnit.MINUTES)) {
                    mvn.destroyForcibly();
                    System.err.println("[错误] mvn verify 超时（5 分钟）。");
                    return 1;
                }
                if (mvn.exitValue() != 0) {
                    System.err.println("[错误] mvn verify 失败（exit=" + mvn.exitValue() + "），请查看上方输出。");
                    return 1;
                }
            } catch (IOException e) {
                System.err.println("[错误] 无法启动 mvn（" + e.getMessage() + "）。");
                System.err.println("       提示：确认 mvn 在 PATH 中（SDKMAN 用户可执行 sdk current maven 检查）。");
                return 1;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 1;
            }
            System.out.println("      构建通过（含生成物自带测试）。");
        } else {
            System.out.println("[1/3] 跳过构建（--skip-build）。");
        }

        // 2. 定位可执行 jar
        Path jar = findJar(dir.resolve("target"));
        if (jar == null) {
            System.err.println("[错误] target/ 下没有可执行 jar（排除 .original）。");
            return 1;
        }

        // 3. 按传输方式冒烟
        return "http".equals(transport) ? verifyHttp(dir, jar) : verifyStdio(dir, jar);
    }

    private boolean wantsClaude() {
        return clients != null && java.util.Arrays.asList(clients).contains("claude");
    }

    private String projectName(Path dir) {
        try {
            Path meta = dir.resolve(".jmcpforge").resolve("metadata.json");
            if (Files.exists(meta)) {
                String name = MAPPER.readTree(meta.toFile()).path("projectName").asText("");
                if (!name.isEmpty()) {
                    return name;
                }
            }
        } catch (IOException ignored) {
            // 回退目录名
        }
        return dir.getFileName().toString();
    }

    /**
     * L3 真实客户端冒烟（✱G2/G3 以实测为准）：headless claude -p 拉起生成物并调用 weather 工具，
     * 断言确定性 mock 文本回传。stdio/http 共用同一命令形态，差异只在 MCP 配置文件。
     */
    private Step runClaudeSmoke(String serverName, Path projectDir, Path jar, URI httpEndpoint, String transport) {
        try {
            ObjectNode cfg = MAPPER.createObjectNode();
            ObjectNode server = cfg.putObject("mcpServers").putObject(serverName);
            if ("http".equals(transport)) {
                server.put("type", "http");
                server.put("url", httpEndpoint.toString());
            } else {
                server.put("command", "java");
                server.put("args", MAPPER.createArrayNode()
                        .add("java").add("-jar").add(jar.toAbsolutePath().toString()));
            }
            Path cfgFile = projectDir.resolve(".jmcpforge").resolve("claude-mcp.json");
            Files.createDirectories(cfgFile.getParent());
            MAPPER.writerWithDefaultPrettyPrinter().writeValue(cfgFile.toFile(), cfg);

            String prompt = "调用 weather 工具查询 Hangzhou 天气，把工具返回的文本原样输出，不要附加任何解释。";
            Process claude;
            if (claudeModel == null || claudeModel.isBlank()) {
                claude = new ProcessBuilder("claude", "-p", "--mcp-config", cfgFile.toString(),
                        "--allowedTools", "mcp__" + serverName + "__weather", prompt)
                        .redirectError(ProcessBuilder.Redirect.INHERIT)
                        .start();
            } else {
                claude = new ProcessBuilder("claude", "-p", "--model", claudeModel,
                        "--mcp-config", cfgFile.toString(),
                        "--allowedTools", "mcp__" + serverName + "__weather", prompt)
                        .redirectError(ProcessBuilder.Redirect.INHERIT)
                        .start();
            }
            // prompt 双通道：位置参数 + stdin（✱G3 实测：仅位置参数时部分版本报 "Input must be provided"）
            try (var stdin = claude.getOutputStream()) {
                stdin.write(prompt.getBytes(StandardCharsets.UTF_8));
                stdin.flush();
            }
            String output;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(claude.getInputStream(), StandardCharsets.UTF_8))) {
                output = reader.lines().collect(java.util.stream.Collectors.joining("\n"));
            }
            if (!claude.waitFor(120, TimeUnit.SECONDS)) {
                claude.destroyForcibly();
                return new Step("真实客户端(Claude Code)", false,
                        "超时（120s）——若反复出现，检查 claude 登录状态（401 会触发重试循环）");
            }
            boolean ok = claude.exitValue() == 0 && output.contains("Hangzhou");
            String detail = ok ? "工具结果经真实 AI 客户端回传成功"
                    : "exit=" + claude.exitValue() + ", output=" + truncate(output);
            return new Step("真实客户端(Claude Code)", ok, detail);
        } catch (IOException e) {
            return new Step("真实客户端(Claude Code)", false, "claude CLI 不可用：" + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Step("真实客户端(Claude Code)", false, "被中断");
        }
    }

    private String truncate(String s) {
        return s.length() > 120 ? s.substring(0, 120) + "…" : s;
    }

    /** 生成物目标 JDK 高于本机时提前失败（mvn 编译报错信息不友好）；元数据缺失/异常时放行 */
    private boolean checkRuntimeMatchesMetadata(Path dir) {
        Path meta = dir.resolve(".jmcpforge").resolve("metadata.json");
        if (!Files.exists(meta)) {
            return true;
        }
        try {
            int target = MAPPER.readTree(meta.toFile()).path("javaVersion").asInt(17);
            if (Runtime.version().feature() < target) {
                System.err.println("[错误] 生成物目标 Java " + target
                        + "，本机 " + System.getProperty("java.version") + " 无法构建。");
                System.err.println("       提示：sdk install java " + target + ".0.x-tem && sdk default java "
                        + target + ".0.x-tem");
                return false;
            }
        } catch (IOException e) {
            System.err.println("[提示] metadata.json 读取失败（" + e.getMessage() + "），跳过 JDK 预检。");
        }
        return true;
    }

    private String readTransport(Path dir) {
        Path meta = dir.resolve(".jmcpforge").resolve("metadata.json");
        if (!Files.exists(meta)) {
            return "stdio"; // 早期版本生成物无元数据，默认 stdio
        }
        try {
            return MAPPER.readTree(meta.toFile()).path("transport").asText("stdio");
        } catch (IOException e) {
            System.err.println("[提示] metadata.json 解析失败（" + e.getMessage() + "），按 stdio 处理。");
            return "stdio";
        }
    }

    private Integer verifyStdio(Path projectDir, Path jar) {
        System.out.println("[2/3] 启动 " + jar.getFileName() + " 并执行协议冒烟 …");
        Report report;
        Process server = null;
        try {
            // ✱K1：显式统一字符集（Windows 默认 GBK 会破坏中文回显断言）
            server = new ProcessBuilder("java", "-Dfile.encoding=UTF-8",
                    "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                    "-jar", jar.toString())
                    .redirectErrorStream(false)
                    .start();
            report = new StdioHarness().run(
                    new BufferedReader(new InputStreamReader(server.getInputStream(), StandardCharsets.UTF_8)),
                    new BufferedWriter(new OutputStreamWriter(server.getOutputStream(), StandardCharsets.UTF_8)));
        } catch (Exception e) {
            System.err.println("[错误] 冒烟执行异常：" + e.getMessage());
            return 1;
        } finally {
            killQuietly(server);
        }
        printReport(report.steps());
        boolean ok = report.ok();
        if (ok && wantsClaude()) {
            System.out.println("[追加] 真实客户端冒烟（claude headless）…");
            Step step = runClaudeSmoke(projectName(projectDir), projectDir, jar, null, "stdio");
            System.out.println("  " + step);
            ok = step.ok();
        }
        return ok ? 0 : 1;
    }

    private Integer verifyHttp(Path projectDir, Path jar) {
        // 验收目标固定为本进程拉起的 127.0.0.1 随机端口（不接收用户 URL，无 SSRF 面）
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        } catch (IOException e) {
            System.err.println("[错误] 无法分配本地端口：" + e.getMessage());
            return 1;
        }
        URI endpoint = URI.create("http://127.0.0.1:" + port + "/mcp");
        System.out.println("[2/3] 启动 " + jar.getFileName() + "（server.port=" + port + "）并执行协议冒烟 …");

        Process server = null;
        try {
            server = new ProcessBuilder("java", "-Dfile.encoding=UTF-8",
                    "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                    "-jar", jar.toString(), "--server.port=" + String.valueOf(port))
                    .redirectErrorStream(false)
                    .start();
            drainStderr(server);

            if (!awaitReady(endpoint)) {
                System.err.println("[错误] 服务 60 秒内未就绪：" + endpoint);
                return 1;
            }

            Report report = new HttpHarness().run(HttpClient.newHttpClient(), endpoint);
            boolean ok = report.ok();
            printReport(report.steps());

            if (ok && conformance) {
                System.out.println("[3/3] 官方 conformance 套件（" + CONFORMANCE_VERSION + "）…");
                if (runConformance(projectDir, endpoint)) {
                    System.out.println("  ✅ conformance — 官方一致性套件通过");
                } else {
                    System.out.println("  ❌ conformance — 官方一致性套件未通过");
                    ok = false;
                }
            }
            if (ok && wantsClaude()) {
                System.out.println("[追加] 真实客户端冒烟（claude headless）…");
                Step step = runClaudeSmoke(projectName(projectDir), projectDir, jar, endpoint, "http");
                System.out.println("  " + step);
                ok = step.ok();
            }
            System.out.println("[通过] 验收完成。按 README 里的片段把 " + endpoint + " 接入 Claude Desktop / Cursor。");
            return ok ? 0 : 1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 1;
        } catch (Exception e) {
            System.err.println("[错误] 冒烟执行异常：" + e.getMessage());
            return 1;
        } finally {
            killQuietly(server);
        }
    }

    /** 轮询等待服务就绪：收到任意 HTTP 状态码即视为监听成功 */
    private boolean awaitReady(URI endpoint) throws InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        HttpRequest probe = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();
        for (int waited = 0; waited < 60_000; waited += 500) {
            try {
                client.send(probe, HttpResponse.BodyHandlers.discarding());
                return true;
            } catch (IOException retrying) {
                TimeUnit.MILLISECONDS.sleep(500);
            }
        }
        return false;
    }

    /** 官方 conformance：npx 不可用则明确跳过；套件退出码即判定；模板基线文件传入 --expected-failures */
    private boolean runConformance(Path projectDir, URI endpoint) throws InterruptedException {
        try {
            new ProcessBuilder("npx", "--version").start();
        } catch (IOException notFound) {
            System.out.println("  [跳过] 未检测到 npx（安装 Node.js 后可跑官方一致性套件）。");
            return true;
        }
        Path baseline = projectDir.resolve("conformance").resolve("expected-failures.yml");
        try {
            Process npx;
            if (Files.exists(baseline)) {
                System.out.println("  （基线：conformance/expected-failures.yml — 模板未实现能力面显式声明）");
                npx = new ProcessBuilder("npx", "-y", "@modelcontextprotocol/conformance@" + CONFORMANCE_VERSION,
                        "server", "--url", endpoint.toString(), "--suite", "active",
                        "--expected-failures", baseline.toString())
                        .inheritIO()
                        .start();
            } else {
                npx = new ProcessBuilder("npx", "-y", "@modelcontextprotocol/conformance@" + CONFORMANCE_VERSION,
                        "server", "--url", endpoint.toString(), "--suite", "active")
                        .inheritIO()
                        .start();
            }
            if (!npx.waitFor(5, TimeUnit.MINUTES)) {
                npx.destroyForcibly();
                System.err.println("  [错误] conformance 超时（5 分钟）。");
                return false;
            }
            return npx.exitValue() == 0;
        } catch (IOException e) {
            System.err.println("  [错误] conformance 执行失败：" + e.getMessage());
            return false;
        }
    }

    private void drainStderr(Process server) {
        Thread errDrain = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(server.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.err.println("  [server] " + line);
                }
            } catch (IOException ignored) {
                // 进程结束时流关闭属正常
            }
        });
        errDrain.setDaemon(true);
        errDrain.start();
    }

    private void printReport(java.util.List<io.jmcpforge.verify.Step> steps) {
        System.out.println("[3/3] 验收结果：");
        for (io.jmcpforge.verify.Step step : steps) {
            System.out.println("  " + step);
        }
    }

    private void killQuietly(Process server) {
        if (server == null) {
            return;
        }
        server.destroy();
        try {
            if (!server.waitFor(2, TimeUnit.SECONDS)) {
                server.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            server.destroyForcibly();
        }
    }

    /** target/ 下最新的可执行 jar（排除 .original） */
    private Path findJar(Path targetDir) {
        if (!Files.isDirectory(targetDir)) {
            return null;
        }
        try (Stream<Path> files = Files.list(targetDir)) {
            return files
                    .filter(p -> p.getFileName().toString().endsWith(".jar")
                            && !p.getFileName().toString().endsWith(".original"))
                    .max(Comparator.comparing(p -> {
                        try {
                            return Files.getLastModifiedTime(p).toMillis();
                        } catch (IOException e) {
                            return 0L;
                        }
                    }))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }
}
