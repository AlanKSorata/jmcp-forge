package io.jmcpforge.cli;

import picocli.CommandLine;

/**
 * CLI 入口：jmcpforge
 */
public final class Main {

    public static void main(String[] args) {
        CommandLine commandLine = new CommandLine(new ForgeCommand());
        int exitCode = commandLine.execute(args);
        System.exit(exitCode);
    }

    private Main() {
    }
}
