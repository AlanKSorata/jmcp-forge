package com.example.sdk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 不启动 stdio 传输的单测：验证工具规格（schema 构建）可用——即 Application 的注册面可构建。
 * 端到端协议冒烟由 jmcpforge verify 完成。
 */
class ApplicationTests {

    @Test
    void toolSpecsAreBuildable() {
        assertNotNull(Application.echoTool());
        assertNotNull(Application.weatherTool());
        assertEquals("echo", Application.echoTool().name());
        assertEquals("weather", Application.weatherTool().name());
    }
}
