package io.jmcpforge.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.jmcpforge.gen.Generator;
import io.jmcpforge.gen.ProjectModel;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * jmcpforge new：生成新的 MCP server 项目（stdio / Streamable HTTP）。
 */
@Command(
        name = "new",
        description = "生成一个新的 MCP server 项目（Spring Boot + Spring AI）。"
)
public class NewCommand implements Callable<Integer> {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,49}$");
    private static final Pattern PKG_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");

    /** transport → 模板映射（✱调整点：新增模板在此登记） */
    private static final Map<String, String> TRANSPORT_TEMPLATE = Map.of(
            "stdio", "spring-ai-stdio",
            "http", "spring-ai-http");

    /** 按模板的版本组合（✱B1/B2 调整点：Spring AI 2.1.1 的 webmvc 传输按 Boot 4.2 编译，须 Framework 7；stdio 在 Boot 3.5 线实证可用；✱F2 SDK 版本 pin 2.2.1） */
    record TemplateProfile(String springBootVersion, String springAiVersion, String mcpSdkVersion) {
    }

    private static final Map<String, TemplateProfile> TEMPLATE_PROFILES = Map.of(
            "spring-ai-stdio", new TemplateProfile("3.5.16", "2.1.1", ""),
            "spring-ai-http", new TemplateProfile("4.2.1", "2.1.1", ""),
            "java-sdk-stdio", new TemplateProfile("", "", "2.2.1"));

    static final String DEFAULT_JAVA_VERSION = "17";
    static final String DEFAULT_GENERATED_VERSION = "0.0.1-SNAPSHOT";
    static final String JMCPFORGE_VERSION = "0.2.0";

    private static final ObjectMapper METADATA_MAPPER = new ObjectMapper();

    @Parameters(index = "0", description = "项目名：小写字母开头，仅小写字母/数字/连字符，如 weather-server")
    private String name;

    @Option(names = "--transport", defaultValue = "stdio",
            description = "传输方式：stdio（默认）| http（Streamable HTTP）")
    private String transport;

    @Option(names = "--pkg", description = "基础包名（≥2 段），默认 io.jmcpforge.<name>")
    private String pkg;

    @Option(names = "--jdk", defaultValue = "17",
            description = "生成物目标 Java 版本：17（默认）| 21。构建生成物需要本机 JDK ≥ 目标")
    private String jdk;

    @Option(names = "--template", description = "直接指定模板 id（覆盖 --transport 的映射）")
    private String template;

    @Option(names = "--dir", description = "目标父目录，默认当前目录")
    private Path parentDir;

    @Option(names = "--dry-run", description = "仅预览将生成的文件树，不写盘")
    private boolean dryRun;

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        // 环境检查：JDK 版本（SDKMAN 场景下 java 来自 PATH）
        if (Runtime.version().feature() < 17) {
            System.err.println("[错误] 需要 JDK 17+，当前 " + System.getProperty("java.version"));
            System.err.println("       提示：sdk install java 17.0.18-tem && sdk default java 17.0.18-tem");
            return 1;
        }
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new ParameterException(spec.commandLine(),
                    "项目名不合法：" + name + "（需小写字母开头，仅小写字母/数字/连字符）");
        }
        String basePkg = (pkg == null || pkg.isBlank())
                ? "io.jmcpforge." + name.replace('-', '_')
                : pkg.trim();
        if (!PKG_PATTERN.matcher(basePkg).matches()) {
            throw new ParameterException(spec.commandLine(),
                    "包名不合法：" + basePkg + "（示例：com.example.weather）");
        }
        if (!List.of("17", "21").contains(jdk)) {
            throw new ParameterException(spec.commandLine(),
                    "jdk 不支持：" + jdk + "（可选 17 | 21）");
        }
        if (Runtime.version().feature() < Integer.parseInt(jdk)) {
            System.err.println("[警告] 本机 JDK " + System.getProperty("java.version")
                    + " 低于目标版本 " + jdk + "：生成可继续，但构建生成物需要 JDK " + jdk + "+。");
            System.err.println("       提示：sdk install java 21.0.x-tem && sdk default java 21.0.x-tem");
        }
        String templateId = resolveTemplateId();

        Path parent = (parentDir != null ? parentDir : Path.of("")).toAbsolutePath().normalize();
        if (!Files.isDirectory(parent)) {
            System.err.println("[错误] 父目录不存在：" + parent);
            return 1;
        }
        Path target = parent.resolve(name);
        if (Files.exists(target)) {
            try (Stream<Path> children = Files.list(target)) {
                if (children.findFirst().isPresent()) {
                    System.err.println("[错误] 目标目录已存在且非空：" + target);
                    System.err.println("       提示：换一个 --dir，或删除/清空该目录后重试。");
                    return 1;
                }
            } catch (IOException e) {
                System.err.println("[错误] 无法读取目标目录：" + target + "（" + e.getMessage() + "）");
                return 1;
            }
        }

        TemplateProfile profile = profileOf(templateId);
        ProjectModel model = new ProjectModel(
                name, basePkg, templateId,
                jdk, profile.springBootVersion(),
                profile.springAiVersion(), profile.mcpSdkVersion(), DEFAULT_GENERATED_VERSION);

        System.out.println((dryRun ? "[预览] 将生成 " : "[生成] ") + target
                + "（transport=" + transport + ", template=" + templateId + "）");
        try {
            new Generator().generate(model, target, dryRun, System.out);
            if (!dryRun) {
                writeMetadata(target, model);
            }
        } catch (IOException e) {
            System.err.println("[错误] 生成失败：" + e.getMessage());
            return 1;
        }

        printNextSteps(target);
        return 0;
    }

    /** --template 显式指定时优先，否则按 --transport 映射 */
    private String resolveTemplateId() {
        if (template != null && !template.isBlank()) {
            return template.trim();
        }
        String mapped = TRANSPORT_TEMPLATE.get(transport);
        if (mapped == null) {
            throw new ParameterException(spec.commandLine(),
                    "transport 不支持：" + transport + "（可选 stdio | http）");
        }
        return mapped;
    }

    /** 模板 → 版本组合（upgrade 复用；未知模板回退 stdio profile） */
    static TemplateProfile profileOf(String templateId) {
        return TEMPLATE_PROFILES.getOrDefault(templateId, TEMPLATE_PROFILES.get("spring-ai-stdio"));
    }

    /** 生成物元数据：verify 路由、未来模板升级策略的基础 */
    private void writeMetadata(Path target, ProjectModel model) throws IOException {
        ObjectNode meta = METADATA_MAPPER.createObjectNode();
        meta.put("jmcpforgeVersion", JMCPFORGE_VERSION);
        meta.put("template", model.getTemplateId());
        meta.put("transport", transport);
        meta.put("projectName", model.getProjectName());
        meta.put("packageName", model.getPackageName());
        meta.put("mainClass", model.getMainClass());
        meta.put("javaVersion", model.getJavaVersion());
        meta.put("springBootVersion", model.getSpringBootVersion());
        meta.put("springAiVersion", model.getSpringAiVersion());
        meta.put("mcpSdkVersion", model.getMcpSdkVersion());
        meta.put("generatedVersion", model.getGeneratedVersion());
        Path metaDir = target.resolve(".jmcpforge");
        Files.createDirectories(metaDir);
        METADATA_MAPPER.writerWithDefaultPrettyPrinter()
                .writeValue(metaDir.resolve("metadata.json").toFile(), meta);
    }

    private void printNextSteps(Path target) {
        System.out.println();
        System.out.println("完成。下一步（3 条命令）：");
        System.out.println("  1. cd " + target);
        System.out.println("     mvn verify          # 生成物自带测试 + 打包");
        System.out.println("  2. jmcpforge verify .   # initialize → tools/list → tools/call 协议冒烟"
                + ("http".equals(transport) ? "（可加 --conformance 跑官方一致性套件）" : ""));
        System.out.println("  3. 按 README.md 中的片段接入 Claude Desktop / Cursor"
                + ("http".equals(transport) ? "（Streamable HTTP，默认 http://localhost:8080/mcp）" : "（stdio 由客户端拉起，无需手动启动）"));
    }
}
