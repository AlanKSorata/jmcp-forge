package io.jmcpforge.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewCommandTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path tmp;

    private int execute(String... args) {
        CommandLine commandLine = new CommandLine(new ForgeCommand());
        return commandLine.execute(args);
    }

    @Test
    void generatesProjectTree() throws Exception {
        int code = execute("new", "weather-server", "--pkg", "com.example.weather",
                "--dir", tmp.toString());
        assertEquals(0, code);

        Path project = tmp.resolve("weather-server");
        assertTrue(Files.exists(project.resolve("pom.xml")));
        assertTrue(Files.exists(project.resolve("src/main/java/com/example/weather/Application.java")));
        assertTrue(Files.exists(project.resolve("src/main/java/com/example/weather/tools/ExampleTools.java")));
        assertTrue(Files.exists(project.resolve("src/main/resources/application.yml")));
        assertTrue(Files.exists(project.resolve("src/test/java/com/example/weather/tools/ExampleToolsTest.java")));
        assertTrue(Files.exists(project.resolve("src/test/java/com/example/weather/ApplicationTests.java")));
        assertTrue(Files.exists(project.resolve("README.md")));

        String pom = Files.readString(project.resolve("pom.xml"));
        assertTrue(pom.contains("spring-ai-starter-mcp-server"), "pom 应包含 MCP server starter");
        assertTrue(pom.contains("<version>3.5.16</version>"), "pom 应锁定 Boot 版本");

        String yml = Files.readString(project.resolve("src/main/resources/application.yml"));
        assertTrue(yml.contains("stdio: true"), "application.yml 应启用 stdio");
        assertTrue(yml.contains("banner-mode: off"), "stdio 下必须关闭 banner");

        String tools = Files.readString(project.resolve("src/main/java/com/example/weather/tools/ExampleTools.java"));
        assertTrue(tools.contains("@McpTool(name = \"echo\""));
        assertTrue(tools.contains("@McpTool(name = \"weather\""));

        JsonNode meta = MAPPER.readTree(project.resolve(".jmcpforge/metadata.json").toFile());
        assertEquals("stdio", meta.path("transport").asText(), "默认 transport=stdio");
        assertEquals("3.5.16", meta.path("springBootVersion").asText(), "stdio 模板用 Boot 3.5 线");
    }

    @Test
    void generatesHttpProjectWithMetadata() throws Exception {
        int code = execute("new", "blog-mcp", "--pkg", "com.example.blog",
                "--transport", "http", "--dir", tmp.toString());
        assertEquals(0, code);

        Path project = tmp.resolve("blog-mcp");
        String pom = Files.readString(project.resolve("pom.xml"));
        assertTrue(pom.contains("spring-ai-starter-mcp-server-webmvc"), "http 模板应用 webmvc starter");
        assertTrue(pom.contains("<version>4.2.1</version>"), "http 模板用 Boot 4.2 线");

        String yml = Files.readString(project.resolve("src/main/resources/application.yml"));
        assertTrue(yml.contains("protocol: STREAMABLE"), "http 模板应启用 STREAMABLE");
        assertTrue(yml.contains("port: 8080"), "http 模板应配置 server.port");

        JsonNode meta = MAPPER.readTree(project.resolve(".jmcpforge/metadata.json").toFile());
        assertEquals("http", meta.path("transport").asText());
        assertEquals("spring-ai-http", meta.path("template").asText());
    }

    @Test
    void generatesJavaSdkProject() throws Exception {
        int code = execute("new", "sdk-server", "--pkg", "com.example.sdk",
                "--template", "java-sdk-stdio", "--dir", tmp.toString());
        assertEquals(0, code);

        Path project = tmp.resolve("sdk-server");
        String pom = Files.readString(project.resolve("pom.xml"));
        assertTrue(pom.contains("io.modelcontextprotocol.sdk</groupId>"), "pom 应依赖官方 SDK");
        assertTrue(pom.contains("mcp-shade-plugin") || pom.contains("<artifactId>maven-shade-plugin</artifactId>"),
                "SDK 模板用 shade 打包");
        assertFalse(pom.contains("spring"), "纯 SDK 模板不应含 Spring 依赖");

        String app = Files.readString(project.resolve("src/main/java/com/example/sdk/Application.java"));
        assertTrue(app.contains("McpServer.sync"), "应用应基于 SDK sync server");
        assertTrue(app.contains("StdioServerTransportProvider"), "应用应使用 stdio 传输");

        JsonNode meta = MAPPER.readTree(project.resolve(".jmcpforge/metadata.json").toFile());
        assertEquals("java-sdk-stdio", meta.path("template").asText());
        assertEquals("2.2.1", meta.path("mcpSdkVersion").asText());
        assertEquals("stdio", meta.path("transport").asText(), "SDK 模板走 stdio 验收路径");
    }

    @Test
    void generatesWithJdk21Target() throws Exception {
        int code = execute("new", "jdk21-app", "--pkg", "com.example.j21",
                "--jdk", "21", "--dir", tmp.toString());
        assertEquals(0, code, "本机 JDK 低于目标时也应允许生成（仅警告）");

        Path project = tmp.resolve("jdk21-app");
        String pom = Files.readString(project.resolve("pom.xml"));
        assertTrue(pom.contains("<java.version>21</java.version>"), "jdk 选项应传导到 pom");

        JsonNode meta = MAPPER.readTree(project.resolve(".jmcpforge/metadata.json").toFile());
        assertEquals("21", meta.path("javaVersion").asText());
    }

    @Test
    void rejectsUnknownJdk() {
        int code = execute("new", "demo", "--jdk", "25", "--dir", tmp.toString());
        assertEquals(2, code, "未知 jdk 值应触发 picocli 参数异常（exit=2）");
    }

    @Test
    void rejectsUnknownTransport() {
        int code = execute("new", "demo", "--transport", "grpc", "--dir", tmp.toString());
        assertEquals(2, code, "未知 transport 应触发 picocli 参数异常（exit=2）");
    }

    @Test
    void rejectsInvalidPackageName() {
        int code = execute("new", "demo", "--pkg", "invalid-package", "--dir", tmp.toString());
        assertEquals(2, code, "非法包名应触发 picocli 参数异常（exit=2）");
    }

    @Test
    void rejectsInvalidProjectName() {
        int code = execute("new", "My_Server", "--dir", tmp.toString());
        assertEquals(2, code, "非法项目名/pkgs 应触发 picocli 参数异常（exit=2）");
    }

    @Test
    void rejectsNonEmptyTargetDir() throws Exception {
        Path target = tmp.resolve("demo");
        Files.createDirectories(target);
        Files.writeString(target.resolve("existing.txt"), "x");
        int code = execute("new", "demo", "--dir", tmp.toString());
        assertEquals(1, code, "目标目录非空应报错退出");
    }

    @Test
    void dryRunWritesNothing() {
        int code = execute("new", "demo", "--dir", tmp.toString(), "--dry-run");
        assertEquals(0, code);
        assertFalse(Files.exists(tmp.resolve("demo")), "dry-run 不应写盘");
    }
}
