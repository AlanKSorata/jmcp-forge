package io.jmcpforge.gen;

/**
 * 模板变量模型：Mustache 渲染的数据源。
 * 字段均通过 getter 暴露（jmustache 按 getter 解析）。
 */
public class ProjectModel {

    private final String projectName;      // 用户输入的项目名（目录名）
    private final String packageName;      // 基础包名
    private final String templateId;       // 模板标识，如 spring-ai-stdio
    private final String javaVersion;      // 生成物 java.version
    private final String springBootVersion;
    private final String springAiVersion;
    private final String mcpSdkVersion;    // 纯 SDK 模板使用；Spring 模板为空串
    private final String generatedVersion; // 生成物 pom version

    public ProjectModel(String projectName, String packageName, String templateId,
                        String javaVersion, String springBootVersion,
                        String springAiVersion, String mcpSdkVersion, String generatedVersion) {
        this.projectName = projectName;
        this.packageName = packageName;
        this.templateId = templateId;
        this.javaVersion = javaVersion;
        this.springBootVersion = springBootVersion;
        this.springAiVersion = springAiVersion;
        this.mcpSdkVersion = mcpSdkVersion;
        this.generatedVersion = generatedVersion;
    }

    public String getProjectName() {
        return projectName;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getTemplateId() {
        return templateId;
    }

    public String getJavaVersion() {
        return javaVersion;
    }

    public String getSpringBootVersion() {
        return springBootVersion;
    }

    public String getSpringAiVersion() {
        return springAiVersion;
    }

    public String getMcpSdkVersion() {
        return mcpSdkVersion;
    }

    public String getGeneratedVersion() {
        return generatedVersion;
    }

    /** 包名转路径，用于模板里的目录展开 */
    public String getPackagePath() {
        return packageName.replace('.', '/');
    }

    /** 生成物主类全限定名 */
    public String getMainClass() {
        return packageName + ".Application";
    }

    /** 生成物 jar 文件名（shade/spring-boot repackage 后） */
    public String getJarName() {
        return projectName + "-" + generatedVersion + ".jar";
    }
}
