package io.jmcpforge.verify;

import java.util.List;

/** 单步验收结果 */
public record Step(String name, boolean ok, String detail) {
    @Override
    public String toString() {
        return (ok ? "✅ " : "❌ ") + name + (detail.isEmpty() ? "" : " — " + detail);
    }
}
