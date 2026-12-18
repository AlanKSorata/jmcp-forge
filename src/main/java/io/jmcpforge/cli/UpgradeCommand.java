package io.jmcpforge.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.jmcpforge.gen.Generator;
import io.jmcpforge.gen.ProjectModel;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

/**
 * jmcpforge upgrade：把已生成项目升级到当前模板。
 * 三态分类：未变更（跳过）/ 新增（复制）/ 用户已修改（默认保留用户版，--take-template 才覆盖）。
 * 报告落盘 .jmcpforge/upgrade-report.md，metadata 的 jmcpforgeVersion 随 apply 刷新。
 */
@Command(
        name = "upgrade",
        description = "将已生成的 MCP server 项目升级到当前模板（默认保留用户修改）。"
)
public class UpgradeCommand implements Callable<Integer> {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    record Classification(String relPath, String state) {
        static final String UNCHANGED = "未变更";
        static final String ADDED = "新增";
        static final String MODIFIED = "用户已修改";
    }

    @Parameters(index = "0", description = "生成物项目目录")
    private Path projectDir;

    @Option(names = "--apply", description = "执行升级（缺省为 dry-run，只出报告）")
    private boolean apply;

    @Option(names = "--take-template", description = "用户已修改的文件也以模板版本覆盖（默认保留用户版）")
    private boolean takeTemplate;

    @Override
    public Integer call() {
        Path dir = projectDir.toAbsolutePath().normalize();
        Path metadataFile = dir.resolve(".jmcpforge").resolve("metadata.json");
        if (!Files.exists(metadataFile)) {
            System.err.println("[错误] 找不到 " + metadataFile);
            System.err.println("       提示：upgrade 只适用于 jmcpforge 生成（含 .jmcpforge/metadata.json）的项目。");
            return 1;
        }
        JsonNode meta;
        try {
            meta = MAPPER.readTree(metadataFile.toFile());
        } catch (IOException e) {
            System.err.println("[错误] metadata.json 解析失败：" + e.getMessage());
            return 1;
        }

        String template = meta.path("template").asText("");
        ProjectModel model = new ProjectModel(
                meta.path("projectName").asText(),
                meta.path("packageName").asText(),
                template,
                meta.path("javaVersion").asText(NewCommand.DEFAULT_JAVA_VERSION),
                meta.path("springBootVersion").asText(""),
                meta.path("springAiVersion").asText(""),
                meta.path("mcpSdkVersion").asText(""),
                meta.path("generatedVersion").asText(NewCommand.DEFAULT_GENERATED_VERSION));

        // 渲染当前模板到 staging（静默输出）
        Path staging;
        try {
            staging = Files.createTempDirectory("jmcpforge-upgrade-");
            PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
            new Generator().generate(model, staging, false, quiet);
        } catch (IOException e) {
            System.err.println("[错误] 模板渲染失败（模板 " + template + " 可能不存在）：" + e.getMessage());
            return 1;
        }

        List<Classification> classes;
        try {
            classes = classify(staging, dir);
        } catch (IOException e) {
            System.err.println("[错误] 文件对比失败：" + e.getMessage());
            return 1;
        }
        if (classes.isEmpty()) {
            System.err.println("[错误] 模板渲染产物为空（模板 " + template + " 异常）。");
            return 1;
        }

        // 报告（打印 + 落盘）
        List<String> report = new ArrayList<>();
        report.add("# jmcpforge upgrade 报告");
        report.add("");
        report.add("- 项目：" + dir);
        report.add("- 模板：" + template + "（升级到 jmcpforge " + NewCommand.JMCPFORGE_VERSION + "）");
        report.add("- 模式：" + (apply ? "--apply" + (takeTemplate ? " --take-template" : "") : "dry-run（未写盘）"));
        report.add("");
        for (Classification c : classes) {
            report.add("- [" + c.state() + "] " + c.relPath());
        }
        long modified = classes.stream().filter(c -> c.state().equals(Classification.MODIFIED)).count();
        report.add("");
        report.add("结论：" + (modified == 0 ? "无需干预，模板与项目一致。"
                : modified + " 个文件被用户修改过" + (apply && !takeTemplate
                ? "，已保留用户版本（如需以模板覆盖：jmcpforge upgrade " + dir + " --apply --take-template）"
                : (apply ? "，已按 --take-template 覆盖。" : "。"))));

        try {
            Path reportFile = dir.resolve(".jmcpforge").resolve("upgrade-report.md");
            Files.writeString(reportFile, String.join("\n", report) + "\n", StandardCharsets.UTF_8);
            System.out.println("[报告] " + reportFile);
        } catch (IOException e) {
            System.err.println("[错误] 报告写盘失败：" + e.getMessage());
            return 1;
        }

        // apply：执行复制动作
        if (apply) {
            try {
                for (Classification c : classes) {
                    boolean shouldCopy = c.state().equals(Classification.ADDED)
                            || (c.state().equals(Classification.MODIFIED) && takeTemplate);
                    if (!shouldCopy) {
                        continue;
                    }
                    Path src = staging.resolve(c.relPath());
                    Path dst = dir.resolve(c.relPath());
                    Files.createDirectories(dst.getParent());
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                }
                refreshMetadata(metadataFile, meta);
            } catch (IOException e) {
                System.err.println("[错误] 升级写盘失败：" + e.getMessage());
                return 1;
            }
        }

        cleanup(staging);
        System.out.println(report.get(report.size() - 1));
        return 0;
    }

    private List<Classification> classify(Path staging, Path project) throws IOException {
        List<Classification> result = new ArrayList<>();
        try (Stream<Path> files = Files.walk(staging)) {
            List<Path> sorted = files.sorted().toList();
            for (Path staged : sorted) {
                if (Files.isDirectory(staged)) {
                    continue;
                }
                String rel = staging.relativize(staged).toString();
                Path existing = project.resolve(rel);
                if (!Files.exists(existing)) {
                    result.add(new Classification(rel, Classification.ADDED));
                } else if (Arrays.equals(
                        Files.readAllBytes(staged), Files.readAllBytes(existing))) {
                    result.add(new Classification(rel, Classification.UNCHANGED));
                } else {
                    result.add(new Classification(rel, Classification.MODIFIED));
                }
            }
        }
        return result;
    }

    /** apply 后把 metadata 刷新到当前 jmcpforge 版本（✱H1：版本组合随模板演进） */
    private void refreshMetadata(Path metadataFile, JsonNode meta) throws IOException {
        String template = meta.path("template").asText();
        NewCommand.TemplateProfile profile = NewCommand.profileOf(template);
        ObjectNode updated = (ObjectNode) meta;
        updated.put("jmcpforgeVersion", NewCommand.JMCPFORGE_VERSION);
        updated.put("springBootVersion", profile.springBootVersion());
        updated.put("springAiVersion", profile.springAiVersion());
        updated.put("mcpSdkVersion", profile.mcpSdkVersion());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(metadataFile.toFile(), updated);
    }

    private void cleanup(Path staging) {
        try (Stream<Path> files = Files.walk(staging)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // 临时目录清理失败不影响结果
        }
    }
}
