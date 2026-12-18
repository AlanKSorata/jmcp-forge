package com.example.sdk.tools;

/**
 * 纯 Java 工具实现：无任何框架注解，注册与 schema 构建在 Application 中完成。
 * 输出与 spring-ai 模板保持一致（确定性 mock），便于 jmcpforge verify 复用同一套断言。
 */
public final class ExampleTools {

    public static final String WEATHER_HANGZHOU = "Hangzhou: 晴, 18°C (mock)";

    public String echo(String text) {
        return text;
    }

    public String weather(String city) {
        return city + ": 晴, 18°C (mock)";
    }
}
