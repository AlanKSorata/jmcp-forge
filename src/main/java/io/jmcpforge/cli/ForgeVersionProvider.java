package io.jmcpforge.cli;

import picocli.CommandLine.IVersionProvider;

import java.io.InputStream;
import java.util.Properties;

/**
 * 版本号单一事实源：shade 后 jar 内的 META-INF/maven pom.properties（随 pom 版本走），
 * 读不到时回退 NewCommand.JMCPFORGE_VERSION。避免 @Command(version=...) 硬编码漂移。
 */
public class ForgeVersionProvider implements IVersionProvider {

    @Override
    public String[] getVersion() {
        String path = "/META-INF/maven/io.jmcpforge/jmcp-forge-cli/pom.properties";
        try (InputStream in = ForgeVersionProvider.class.getResourceAsStream(path)) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String v = props.getProperty("version");
                if (v != null && !v.isBlank()) {
                    return new String[]{"jmcpforge " + v};
                }
            }
        } catch (Exception ignored) {
            // 回退到常量
        }
        return new String[]{"jmcpforge " + NewCommand.JMCPFORGE_VERSION};
    }
}
