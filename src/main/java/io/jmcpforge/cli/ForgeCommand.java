package io.jmcpforge.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

/**
 * 根命令：jmcpforge [new|verify]
 */
@Command(
        name = "jmcpforge",
        mixinStandardHelpOptions = true,
        versionProvider = ForgeVersionProvider.class,
        description = "Java MCP server 脚手架：生成开箱即用、可通过协议冒烟验证的 MCP server 项目。",
        subcommands = {NewCommand.class, VerifyCommand.class, UpgradeCommand.class}
)
public class ForgeCommand implements Runnable {

    @Override
    public void run() {
        // 未带子命令时打印帮助
        CommandLine.usage(this, System.out);
    }
}
