package io.jmcpforge.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpgradeCommandTest {

    @TempDir
    Path tmp;

    private int execute(String... args) {
        CommandLine commandLine = new CommandLine(new ForgeCommand());
        return commandLine.execute(args);
    }

    private String report(Path project) throws Exception {
        return Files.readString(project.resolve(".jmcpforge/upgrade-report.md"));
    }

    @Test
    void freshProjectDryRunReportsAllUnchanged() throws Exception {
        execute("new", "demo", "--dir", tmp.toString());
        Path project = tmp.resolve("demo");
        String before = Files.readString(project.resolve("README.md"));

        int code = execute("upgrade", project.toString());
        assertEquals(0, code);
        String text = report(project);
        assertTrue(text.contains("dry-run"), "缺省应为 dry-run");
        assertFalse(text.contains("[用户已修改]"), "全新项目不应有用户修改文件");
        String after = Files.readString(project.resolve("README.md"));
        assertEquals(before, after, "dry-run 不应改动文件");
    }

    @Test
    void modifiedFileClassifiedAndPreservedByDefault() throws Exception {
        execute("new", "demo", "--dir", tmp.toString());
        Path project = tmp.resolve("demo");
        String userText = "# 用户自定义标题\n用户改过的内容\n";
        Files.writeString(project.resolve("README.md"), userText);

        assertEquals(0, execute("upgrade", project.toString(), "--apply"));
        String text = report(project);
        assertTrue(text.contains("[用户已修改] README.md"), "应识别用户修改: " + text);
        assertEquals(userText, Files.readString(project.resolve("README.md")),
                "默认策略必须保留用户版本");
        assertTrue(text.contains("已保留用户版本"), "报告应说明保留策略");
    }

    @Test
    void takeTemplateOverwritesModifiedFile() throws Exception {
        execute("new", "demo", "--dir", tmp.toString());
        Path project = tmp.resolve("demo");
        Path readme = project.resolve("README.md");
        String templateVersion = Files.readString(readme); // 原始模板输出快照
        Files.writeString(readme, "用户改过");

        assertEquals(0, execute("upgrade", project.toString(), "--apply", "--take-template"));

        assertEquals(templateVersion, Files.readString(readme),
                "--take-template 应覆盖回当前模板版本");
    }

    @Test
    void applyRefreshesMetadataVersion() throws Exception {
        execute("new", "demo", "--dir", tmp.toString());
        Path project = tmp.resolve("demo");
        Path metadata = project.resolve(".jmcpforge/metadata.json");
        // 模拟旧版本生成物（与 NewCommand.JMCPFORGE_VERSION 无关的任意旧值）
        String aged = Files.readString(metadata)
                .replaceAll("\"jmcpforgeVersion\" : \"[^\"]+\"", "\"jmcpforgeVersion\" : \"0.0.9\"");
        Files.writeString(metadata, aged);

        assertEquals(0, execute("upgrade", project.toString(), "--apply"));
        String updated = Files.readString(metadata);
        assertTrue(updated.contains("\"" + NewCommand.JMCPFORGE_VERSION + "\""),
                "apply 后 metadata 应回到当前版本 " + NewCommand.JMCPFORGE_VERSION);
    }

    @Test
    void rejectsProjectWithoutMetadata() throws Exception {
        Path plain = tmp.resolve("plain");
        Files.createDirectories(plain);
        Files.writeString(plain.resolve("pom.xml"), "<project/>");
        int code = execute("upgrade", plain.toString());
        assertEquals(1, code, "缺 .jmcpforge/metadata.json 应拒绝升级");
    }
}
