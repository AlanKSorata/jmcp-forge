package com.example.weather.tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExampleToolsTest {

    @Test
    void echoReturnsSameText() {
        assertEquals("你好", new ExampleTools().echo("你好"));
    }

    @Test
    void weatherIsDeterministic() {
        assertEquals("Hangzhou: 晴, 18°C (mock)", new ExampleTools().weather("Hangzhou"));
    }
}
