package com.example.sdk.tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExampleToolsTest {

    @Test
    void echoReturnsSameText() {
        assertEquals("你好", new ExampleTools().echo("你好"));
    }

    @Test
    void weatherIsDeterministic() {
        assertEquals(ExampleTools.WEATHER_HANGZHOU, new ExampleTools().weather("Hangzhou"));
    }
}
