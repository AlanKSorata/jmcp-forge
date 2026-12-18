package io.jmcpforge.gen;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 模板渲染与文件写出。
 * 模板清单由 resources/templates/&lt;templateId&gt;/_files.txt 声明，
 * 每行一个模板相对路径，支持 {@code {{packagePath}}} 等路径变量；
 * 以 .mustache 结尾的文件做内容渲染，其余原样复制。
 */
public class Generator {

    private final Mustache.Compiler compiler = Mustache.compiler().escapeHTML(false);

    public void generate(ProjectModel model, Path targetDir, boolean dryRun, PrintStream out) throws IOException {
        List<String> entries = readTemplateList(model.getTemplateId());
        for (String raw : entries) {
            Template pathTemplate = compiler.compile(raw);
            String relPath = pathTemplate.execute(model);
            boolean render = relPath.endsWith(".mustache");
            String outPath = render ? relPath.substring(0, relPath.length() - ".mustache".length()) : relPath;

            String content = readTemplateResource(model.getTemplateId(), raw);
            if (render) {
                Template bodyTemplate = compiler.compile(content);
                content = bodyTemplate.execute(model);
            }

            Path target = targetDir.resolve(outPath);
            out.println("  " + outPath + (dryRun ? "   (dry-run)" : ""));
            if (!dryRun) {
                Files.createDirectories(target.getParent());
                Files.writeString(target, content, StandardCharsets.UTF_8);
            }
        }
    }

    private List<String> readTemplateList(String templateId) throws IOException {
        List<String> entries = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                openResource("templates/" + templateId + "/_files.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    entries.add(trimmed);
                }
            }
        }
        if (entries.isEmpty()) {
            throw new IOException("模板清单为空：templates/" + templateId + "/_files.txt");
        }
        return entries;
    }

    private String readTemplateResource(String templateId, String entry) throws IOException {
        try (InputStream in = openResource("templates/" + templateId + "/" + entry);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        }
    }

    private InputStream openResource(String path) throws IOException {
        InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (in == null) {
            throw new IOException("classpath 资源缺失：" + path);
        }
        return in;
    }
}
